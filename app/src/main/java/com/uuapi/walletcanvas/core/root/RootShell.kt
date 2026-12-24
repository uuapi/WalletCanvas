package com.uuapi.walletcanvas.core.root

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

object RootShell {
    const val WALLET_PACKAGE = "com.google.android.apps.walletnfcrel"
    const val BRIDGE_DIR = "/data/data/$WALLET_PACKAGE/files/walletcanvas"
    const val CACHE_DIR = "/data/data/$WALLET_PACKAGE/cache/image_manager_disk_cache"

    data class Result(val ok: Boolean, val stdout: String, val stderr: String)

    /**
     * KernelSU / Magisk / APatch expose `su -M` to enter the global mount namespace. Without it
     * the root shell inherits the calling app's namespace, where /data/data only contains this
     * app (and GMS) — Wallet's data dir would look like it does not exist. Probed once and
     * falling back to plain `su -c` on frameworks that do not support the flag.
     */
    private val mountMaster: Boolean by lazy { detectMountMaster() }

    private fun detectMountMaster(): Boolean = try {
        val process = ProcessBuilder("su", "-M", "-c", "id -u")
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().use { it.readText() }
        val finished = process.waitFor(5, TimeUnit.SECONDS)
        finished && process.exitValue() == 0 && out.trim() == "0"
    } catch (t: Throwable) {
        false
    }

    private fun shell(command: String): ProcessBuilder =
        if (mountMaster) ProcessBuilder("su", "-M", "-c", command)
        else ProcessBuilder("su", "-c", command)

    /**
     * Runs a command through `su -c`.
     *
     * [stdin] is fed through the process pipe instead of being embedded in the command line:
     * Linux limits a single argv entry to 128 KB, and a base64-encoded card PNG easily exceeds
     * that. stdout/stderr are drained on separate threads so a chatty child process cannot
     * deadlock while we are still writing stdin.
     */
    fun run(command: String, timeoutSeconds: Long = 15, stdin: ByteArray? = null): Result {
        return try {
            val process = shell(command)
                .redirectErrorStream(false)
                .start()
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val outReader = Thread({ drain(process.inputStream, stdout) }, "walletcanvas-out").apply {
                isDaemon = true
                start()
            }
            val errReader = Thread({ drain(process.errorStream, stderr) }, "walletcanvas-err").apply {
                isDaemon = true
                start()
            }
            val writer = if (stdin != null) {
                Thread({
                    runCatching {
                        process.outputStream.use { stream ->
                            stream.write(stdin)
                            stream.flush()
                        }
                    }
                }, "walletcanvas-in").apply {
                    isDaemon = true
                    start()
                }
            } else {
                runCatching { process.outputStream.close() }
                null
            }
            val done = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!done) {
                process.destroyForcibly()
                logFailure(command, "timeout after ${timeoutSeconds}s")
                Result(false, stdout.toString(), "timeout after ${timeoutSeconds}s")
            } else {
                outReader.join(1000)
                errReader.join(1000)
                writer?.join(1000)
                val ok = process.exitValue() == 0
                if (!ok) logFailure(command, stderr.toString())
                Result(ok, stdout.toString(), stderr.toString())
            }
        } catch (t: Throwable) {
            logFailure(command, t.message ?: t.toString())
            Result(false, "", t.message ?: t.toString())
        }
    }

    /** Logs failing root commands (truncated: the command may carry base64 payloads). */
    private fun logFailure(command: String, detail: String) {
        if (detail.contains("No such file", ignoreCase = true)) return // bridge files start absent
        runCatching {
            android.util.Log.w(
                "WalletCanvasRoot",
                "cmd=${command.take(140)} err=${detail.trim().take(240)}",
            )
        }
    }

    private fun drain(stream: java.io.InputStream, sink: StringBuilder) {
        runCatching {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                val buffer = CharArray(4096)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    synchronized(sink) { sink.append(buffer, 0, read) }
                }
            }
        }
    }

    /** Writes UTF-8 text by piping it to `cat > path`; no shell quoting or argv size limit. */
    fun writeText(path: String, content: String): Result =
        run("mkdir -p '${path.substringBeforeLast('/')}' && cat > '$path'", stdin = content.toByteArray(Charsets.UTF_8))

    /** Decodes Base64 on the device and writes binary bytes; used for artwork PNG files. */
    fun writeBase64(path: String, base64: String): Result =
        run(
            "mkdir -p '${path.substringBeforeLast('/')}' && base64 -d > '$path'",
            stdin = base64.toByteArray(Charsets.US_ASCII),
        )

    fun appendText(path: String, content: String): Result =
        run("mkdir -p '${path.substringBeforeLast('/')}' && cat >> '$path'", stdin = content.toByteArray(Charsets.UTF_8))

    fun forceStopWallet(): Result = run("am force-stop $WALLET_PACKAGE")

    fun hasRoot(): Boolean = run("id -u").stdout.trim() == "0"
}
