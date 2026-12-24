package com.uuapi.walletcanvas.core.library

import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Online card-art sources used by the in-app library.
 *
 * - Cardentify (cards.no2.ac): public JSON index at `/api/cards` with images on its R2 CDN.
 * - CardArt (cardart.cc): site-internal search at `/api/search`, WebP variants under
 *   `/img/cards/<id>/v1/` and an original PNG at `/c/<id>/download`.
 *
 * Both galleries are for personal / non-commercial use; images remain the property of their
 * issuers or uploaders. Requests are single-item, on demand, and failures degrade silently.
 */
object CardLibrary {
    const val SOURCE_CARDENTIFY = "Cardentify"
    const val SOURCE_CARDART = "CardArt"

    private const val CARDENTIFY_URL = "https://cards.no2.ac/api/cards"
    private const val CARDART_SEARCH = "https://cardart.cc/api/search?q="
    private const val CARDART_BASE = "https://cardart.cc"
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 16) WalletCanvas"
    private const val CACHE_TTL_MS = 24 * 60 * 60 * 1000L

    data class LibraryItem(
        val source: String,
        val id: String,
        val title: String,
        val issuer: String,
        val brand: String,
        val cardType: String,
        val country: String,
        val bin: String,
        val thumbUrl: String,
        val imageUrl: String,
        val pageUrl: String,
    ) {
        val filename: String get() = "${source.lowercase()}_$id.img"
    }

    // ---------------------------------------------------------------- Cardentify

    /** Full Cardentify index, cached on disk for 24 hours; falls back to a stale cache. */
    fun cardentifyIndex(cacheDir: File, forceRefresh: Boolean = false): List<LibraryItem> {
        val cache = File(cacheDir, "cardentify.json")
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < CACHE_TTL_MS
        if (!forceRefresh && fresh) {
            runCatching { return parseCardentify(cache.readText(Charsets.UTF_8)) }
        }
        val fetched = fetchText(CARDENTIFY_URL)
        if (fetched != null) {
            runCatching {
                cache.parentFile?.mkdirs()
                cache.writeText(fetched, Charsets.UTF_8)
            }
            runCatching { return parseCardentify(fetched) }
        }
        if (cache.isFile) {
            runCatching { return parseCardentify(cache.readText(Charsets.UTF_8)) }
        }
        return emptyList()
    }

    fun parseCardentify(json: String): List<LibraryItem> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LibraryItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val images = o.optJSONArray("images") ?: continue
            if (images.length() == 0) continue
            // Prefer a non-low-quality image, and among those an Apple Pay / official source
            // because Google Pay captures are usually 512x323 thumbnails.
            val candidates = (0 until images.length()).mapNotNull { images.optJSONObject(it) }
            val chosen = candidates.firstOrNull { it.optBoolean("low_quality").not() && it.optString("source") == "Apple Pay" }
                ?: candidates.firstOrNull { it.optBoolean("low_quality").not() }
                ?: candidates.firstOrNull()
                ?: continue
            val imageUrl = chosen.optString("image")
            if (imageUrl.isBlank()) continue
            val card = o.optJSONObject("card")
            val issuer = o.optJSONObject("issuer")
            val bins = o.optJSONArray("bins")?.let { b ->
                (0 until b.length()).mapNotNull { b.optString(it).takeIf { s -> s.isNotBlank() } }
            }.orEmpty()
            out += LibraryItem(
                source = SOURCE_CARDENTIFY,
                id = o.optInt("id").toString(),
                title = o.optString("name").ifBlank { "Card ${o.optInt("id")}" },
                issuer = issuer?.optString("name").orEmpty().ifBlank { issuer?.optString("english_name").orEmpty() },
                brand = card?.optString("brand").orEmpty(),
                cardType = card?.optString("type").orEmpty(),
                country = card?.optString("country").orEmpty(),
                bin = bins.joinToString(" / "),
                thumbUrl = imageUrl,
                imageUrl = imageUrl,
                pageUrl = "https://cards.no2.ac/",
            )
        }
        return out
    }

    /** Case-insensitive match across title, issuer, brand, type, country and BIN. */
    fun filterItems(items: List<LibraryItem>, query: String): List<LibraryItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items
        return items.filter { item ->
            item.title.lowercase().contains(q) ||
                item.issuer.lowercase().contains(q) ||
                item.brand.lowercase().contains(q) ||
                item.cardType.lowercase().contains(q) ||
                item.country.lowercase().contains(q) ||
                item.bin.lowercase().contains(q)
        }
    }

    // ---------------------------------------------------------------- CardArt

    fun searchCardArt(query: String): List<LibraryItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")
        val text = fetchText(CARDART_SEARCH + encoded) ?: return emptyList()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val cards = root.optJSONArray("cards") ?: return emptyList()
        val out = ArrayList<LibraryItem>(cards.length())
        for (i in 0 until cards.length()) {
            val o = cards.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            val images = o.optJSONObject("images")
            val thumbPath = images?.optString("w640").orEmpty()
            val issuer = o.optJSONObject("issuer")
            out += LibraryItem(
                source = SOURCE_CARDART,
                id = id,
                title = o.optString("title").ifBlank { o.optString("titleEn") },
                issuer = issuer?.optString("zh").orEmpty()
                    .ifBlank { issuer?.optString("en").orEmpty() }
                    .ifBlank { issuer?.optString("slug").orEmpty() },
                brand = "",
                cardType = "",
                country = "",
                bin = "",
                thumbUrl = if (thumbPath.startsWith("/")) CARDART_BASE + thumbPath else thumbPath,
                imageUrl = "$CARDART_BASE/img/cards/$id/v1/w1536.webp",
                pageUrl = "$CARDART_BASE/c/$id",
            )
        }
        return out
    }

    // ---------------------------------------------------------------- Download

    /** Downloads one card image into [dir] and returns the local file, or null on failure. */
    fun download(item: LibraryItem, dir: File): File? {
        dir.mkdirs()
        val target = File(dir, item.filename)
        if (target.isFile && target.length() > 1024) return target
        val candidates = when (item.source) {
            SOURCE_CARDENTIFY -> listOf(item.imageUrl)
            else -> listOf(
                item.imageUrl,
                item.imageUrl.replace("w1536", "w1024"),
                item.imageUrl.replace("w1536", "w640"),
                "$CARDART_BASE/c/${item.id}/download",
            )
        }
        for (url in candidates) {
            val bytes = fetchBytes(url) ?: continue
            if (bytes.size < 1024) continue
            if (!isDecodableImage(bytes)) continue
            runCatching { target.writeBytes(bytes) }
            if (target.isFile && target.length() > 1024) return target
        }
        return null
    }

    fun isDecodableImage(bytes: ByteArray): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    // ---------------------------------------------------------------- HTTP

    fun fetchText(url: String, timeoutMs: Int = 20_000): String? {
        val bytes = fetchBytes(url, timeoutMs, accept = "application/json, text/plain, */*") ?: return null
        return runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
    }

    fun fetchBytes(url: String, timeoutMs: Int = 20_000, accept: String = "*/*"): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", accept)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
