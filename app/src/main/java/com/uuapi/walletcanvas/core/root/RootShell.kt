package com.uuapi.walletcanvas.core.root

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

object RootShell {
    const val WALLET_PACKAGE = "com.google.android.apps.walletnfcrel"
    const val BRIDGE_DIR = "/data/data/$WALLET_PACKAGE/files/walletcanvas"
    const val CACHE_DIR = "/data/data/$WALLET_PACKAGE/cache/image_manager_disk_cache"

    data class Result(val ok: Boolean, val stdout: String, val stderr: String)

    fun run(command: String, timeoutSeconds: Long = 15): Result {
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(false)
                .start()
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
            val done = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!done) {
                process.destroyForcibly()
                Result(false, stdout, "timeout after ${timeoutSeconds}s")
            } else {
                Result(process.exitValue() == 0, stdout, stderr)
            }
        } catch (t: Throwable) {
            Result(false, "", t.message ?: t.toString())
        }
    }

    /** Writes UTF-8 text through base64 to avoid shell quoting and newline corruption. */
    fun writeTextBase64(path: String, content: String): Result {
        val encoded = java.util.Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))
        return run("mkdir -p '${path.substringBeforeLast('/')}' && printf '%s' '$encoded' | base64 -d > '$path'")
    }

    fun forceStopWallet(): Result = run("am force-stop $WALLET_PACKAGE")

    fun hasRoot(): Boolean = run("id -u").stdout.trim() == "0"
}
