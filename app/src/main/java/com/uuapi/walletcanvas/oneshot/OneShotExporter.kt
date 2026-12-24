package com.uuapi.walletcanvas.oneshot

import android.graphics.Bitmap
import android.system.Os
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import java.io.ByteArrayOutputStream
import java.io.File

data class FileAttrs(val uid: Int, val gid: Int, val mode: Int, val selinuxContext: String?)

/** Only used by the temporary-root compatibility mode; main path never touches the cache. */
class OneShotExporter(
    private val cacheDir: File = File(com.uuapi.walletcanvas.core.root.RootShell.CACHE_DIR),
    private val originalsDir: File = File("/data/adb/walletcanvas/originals"),
) {
    fun export(artUrl: String, artwork: Bitmap): Boolean = runCatching {
        val key = ArtworkKeys.sha256(artUrl)
        val target = File(cacheDir, "$key.0")
        require(target.isFile) { "缓存文件不存在，请先在 Google Wallet 中浏览该卡片" }
        val attrs = snapshot(target)
        originalsDir.mkdirs()
        val backup = File(originalsDir, "$key.0")
        if (!backup.exists()) target.copyTo(backup, overwrite = false)

        val bytes = ByteArrayOutputStream().use { out ->
            artwork.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        // In-place overwrite: keep inode, owner, mode and SELinux label unchanged.
        target.outputStream().use { it.write(bytes) }
        Os.chown(target.absolutePath, attrs.uid, attrs.gid)
        Os.chmod(target.absolutePath, attrs.mode)
        attrs.selinuxContext?.let { ctx ->
            runCatching {
                Os.setxattr(
                    target.absolutePath,
                    "security.selinux",
                    ctx.toByteArray(Charsets.UTF_8) + byteArrayOf(0),
                    0,
                )
            }
        }
        true
    }.getOrDefault(false)

    private fun snapshot(file: File): FileAttrs {
        val st = Os.stat(file.absolutePath)
        val ctx = runCatching {
            Os.getxattr(file.absolutePath, "security.selinux").toString(Charsets.UTF_8).trimEnd('\u0000')
        }.getOrNull()
        return FileAttrs(st.st_uid, st.st_gid, st.st_mode and 0x1FF, ctx)
    }
}
