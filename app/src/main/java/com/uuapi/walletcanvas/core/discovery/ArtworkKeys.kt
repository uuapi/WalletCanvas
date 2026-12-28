package com.uuapi.walletcanvas.core.discovery

import com.uuapi.walletcanvas.core.model.CardKey
import com.uuapi.walletcanvas.core.model.CardKind
import java.security.MessageDigest

object ArtworkKeys {
    private const val HEX = "0123456789abcdef"

    /** Query parameters that describe the rendered size rather than the card identity. */
    private val SIZE_PARAMS = setOf("w", "h", "s", "sz", "size")

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
        }
    }

    /**
     * Retain size-related query parameters only, dropping volatile tokens/timestamps.
     * Pure string processing (no android.net.Uri) so it is covered by JVM unit tests.
     */
    fun canonicalize(url: String): String {
        val base = stripGoogleImageOptions(url.substringBefore('?').substringBefore('#'))
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return base
        val kept = query.split('&')
            .filter { it.isNotBlank() && it.substringBefore('=') in SIZE_PARAMS }
            .sorted()
        return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
    }

    /**
     * Google's image CDN encodes the requested render size / crop options as a trailing
     * `=w480` / `=s480-c` segment on the photo id (not a query parameter). Wallet's card art
     * loader asks for `<id>=w<px>` while the url published in card data is the bare `<id>`;
     * stripping the options lets both forms resolve to the same card key.
     */
    private fun stripGoogleImageOptions(base: String): String {
        val host = base.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase()
        if (IMAGE_HOSTS.none { host == it || host.endsWith(".$it") }) return base
        val lastSlash = base.lastIndexOf('/')
        if (lastSlash < 0) return base
        val options = base.indexOf('=', lastSlash)
        return if (options > lastSlash + 1) base.substring(0, options) else base
    }

    fun cardKey(url: String): CardKey = CardKey(
        urlSha256 = sha256(url),
        canonicalUrl = canonicalize(url),
        kind = guessKind(url),
    )

    /**
     * Deterministic artwork file name shared by the app (which composes the PNG) and the hook
     * (which looks it up). When [accentFromCard] is set the card key is mixed in so every card
     * gets its own accent-marked variant; otherwise the hash depends only on the design.
     */
    fun artworkHash(
        designId: String,
        updatedAt: Long,
        cardKey: String? = null,
        accentFromCard: Boolean = false,
    ): String {
        val suffix = if (accentFromCard && !cardKey.isNullOrBlank()) ":$cardKey" else ""
        return sha256("$designId:$updatedAt$suffix")
    }

    /** Card kind guess based on URL keywords; used for type labels and template suggestions. */
    fun kindOf(url: String): CardKind = guessKind(url)

    private val IMAGE_EXTENSIONS = listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".avif", ".heic")
    private val IMAGE_HOSTS = listOf("googleusercontent.com", "ggpht.com")

    /**
     * Heuristic used to keep seen.json focused on card artwork. Passive observe sites see every
     * http URL Wallet parses (analytics, icons, legal pages); recording all of them would evict
     * real cards from the 300-line window and clutter the card list. Image files and Google's
     * image CDNs pass; anything the user already mapped is always accepted separately.
     */
    fun isLikelyArtworkUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val base = lower.substringBefore('?').substringBefore('#')
        if (IMAGE_EXTENSIONS.any { base.endsWith(it) }) return true
        return isCardArtCdn(url)
    }

    /**
     * True when [url] is served from Google's image CDN, where Wallet hosts card artwork. URLs on
     * other hosts only look like artwork by file extension, which icons also do, so image-loader
     * auto sites use this stricter check before replacing something.
     */
    fun isCardArtCdn(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val host = lower.substringBefore('?').substringBefore('#')
            .substringAfter("://").substringBefore('/').substringBefore(':')
        return IMAGE_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    private fun guessKind(url: String): CardKind = when {
        url.contains("transit", true) || url.contains("ipass", true) || url.contains("octopus", true) -> CardKind.TRANSIT
        url.contains("ticket", true) || url.contains("boarding", true) || url.contains("event", true) -> CardKind.PASS
        else -> CardKind.PAYMENT
    }
}

/** Resolves an artwork URL against known keys, historical aliases and perceptual similarity. */
class CardIdentityResolver {
    private val aliasByCanonical = mutableMapOf<String, String>()

    fun rememberAlias(url: String, primarySha256: String) {
        aliasByCanonical[ArtworkKeys.canonicalize(url)] = primarySha256
    }

    fun resolve(url: String, knownKeys: Set<String>): String? {
        val direct = ArtworkKeys.sha256(url)
        if (direct in knownKeys) return direct
        aliasByCanonical[ArtworkKeys.canonicalize(url)]?.let { if (it in knownKeys) return it }
        // Fallback: match by URL prefix up to the query string, tolerating signed query changes.
        val prefix = url.substringBefore('?')
        return knownKeys.firstOrNull { key ->
            aliasByCanonical.any { (canonical, sha) -> sha == key && canonical.substringBefore('?') == prefix }
        }
    }
}
