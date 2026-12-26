package com.uuapi.walletcanvas.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads the original card artwork Google Wallet shows for a card, so cards the user has not
 * skinned yet still display their real face in the app instead of a generic placeholder.
 *
 * The image is the same artwork URL Wallet loaded (recorded in seen.json by the hook): it is
 * downloaded once, downscaled to a thumbnail and kept in the app's cache directory. Network
 * failures fall back to null so callers keep their placeholder; failures are remembered for the
 * process lifetime so scrolling does not hammer a dead URL.
 */
internal object OriginalArt {
    private const val MAX_CACHED_FILES = 300
    private const val THUMB_WIDTH = 420
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    /** Card keys whose download already failed in this process. */
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** In-memory copy of the thumbnails so scrolling and tab switches do not re-decode files. */
    private val memory = object : LinkedHashMap<String, ImageBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 24
    }

    /** Stable cache key: canonical URL so size-suffixed / token variants share one download. */
    fun keyFor(url: String): String = ArtworkKeys.sha256(ArtworkKeys.canonicalize(url))

    /**
     * Returns a thumbnail of the original artwork at [url], downloading it on first use.
     * Blocking (disk + network): call from a background dispatcher.
     */
    fun load(context: Context, url: String): ImageBitmap? {
        if (url.isBlank()) return null
        val key = keyFor(url)
        synchronized(memory) { memory[key]?.let { return it } }
        if (key in failed) return null

        val dir = File(context.cacheDir, "originals").apply { mkdirs() }
        val file = File(dir, "$key.img")
        if (!file.isFile || file.length() == 0L) {
            // Also acts as the in-flight guard: a rejected duplicate skips straight to null.
            if (!failed.add(key)) return null
            val ok = download(url, file) || (ArtworkKeys.canonicalize(url).let { it != url && download(it, file) })
            if (!ok) {
                file.delete()
                return null
            }
            failed.remove(key)
            prune(dir, keep = file.name)
        }
        val image = runCatching { decodeThumb(file) }.getOrNull()
        if (image == null) {
            // Unreadable or not an image (e.g. an HTML error page was saved): drop it and give up.
            failed.add(key)
            file.delete()
            return null
        }
        synchronized(memory) { memory[key] = image }
        return image
    }

    private fun download(url: String, dest: File): Boolean = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "image/*")
        }
        try {
            val tmp = File(dest.parentFile, dest.name + ".tmp")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (tmp.length() == 0L) {
                tmp.delete()
                return@runCatching false
            }
            if (!tmp.renameTo(dest)) {
                dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.delete()
                    return@runCatching false
                }
            }
            true
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    /** Decodes [file] at most [THUMB_WIDTH] wide (subsampled while decoding, then scaled). */
    private fun decodeThumb(file: File): ImageBitmap? { // returns null when the file is not an image
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_WIDTH) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scaled = if (decoded.width > THUMB_WIDTH) {
            val height = (decoded.height.toLong() * THUMB_WIDTH / decoded.width).toInt().coerceAtLeast(1)
            decoded.scale(THUMB_WIDTH, height).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        return scaled.asImageBitmap()
    }

    /** Keeps the cache directory bounded: drops the oldest files once it grows past the cap. */
    private fun prune(dir: File, keep: String) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".img") } ?: return
        if (files.size <= MAX_CACHED_FILES) return
        files.filter { it.name != keep }
            .sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_FILES)
            .forEach { it.delete() }
    }
}
