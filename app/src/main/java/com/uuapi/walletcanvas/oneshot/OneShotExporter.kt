package com.uuapi.walletcanvas.oneshot

import android.graphics.Bitmap
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.root.RootShell
import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * Temporary-root compatibility mode: overwrites one Glide disk-cache entry in place.
 *
 * Runs through the `su` shell because the app process itself is not root. The original file is
 * copied to /data/adb/walletcanvas/originals first, and writing to the existing file with `>`
 * keeps its inode, owner, mode and SELinux label intact. The main hook path never touches the
 * cache directory.
 */
class OneShotExporter(
    private val cacheDir: String = RootShell.CACHE_DIR,
    private val originalsDir: String = "/data/adb/walletcanvas/originals",
) {
    fun export(artUrl: String, artwork: Bitmap): Boolean = runCatching {
        val key = ArtworkKeys.sha256(artUrl)
        val target = "$cacheDir/$key.0"
        if (!RootShell.run("test -f '$target'").ok) return false
        val backup = "$originalsDir/$key.0"
        RootShell.run("mkdir -p '$originalsDir' && ([ -f '$backup' ] || cp -p '$target' '$backup')")
        val bytes = ByteArrayOutputStream().use { out ->
            artwork.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        RootShell.writeBase64(target, Base64.getEncoder().encodeToString(bytes)).ok
    }.getOrDefault(false)

    /** Restores the backed-up original cache entry if one exists. */
    fun restore(artUrl: String): Boolean {
        val key = ArtworkKeys.sha256(artUrl)
        val backup = "$originalsDir/$key.0"
        val target = "$cacheDir/$key.0"
        return RootShell.run("[ -f '$backup' ] && cp -p '$backup' '$target'").ok
    }
}
