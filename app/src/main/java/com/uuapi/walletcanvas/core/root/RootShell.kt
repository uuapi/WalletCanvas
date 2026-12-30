package com.uuapi.walletcanvas.core.root

import android.annotation.SuppressLint
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

// Wallet's own private data directories, addressed by absolute path from the root side: the app
// process cannot use Context.getFilesDir() for another package.
@SuppressLint("SdCardPath")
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

    private const val WALLET_DATA = "/data/data/$WALLET_PACKAGE"

    /**
     * Shell snippet that writes stdin to a temp file next to [path] and renames it into place,
     * so readers (the hook process) never observe a truncated or half-written file. The directory
     * and the new file are chowned to Wallet's uid (best effort) so the hook can keep appending
     * to files such as seen.json after the app-side root writer replaces them.
     */
    private fun atomicWriteCommand(path: String, decodeBase64: Boolean): String {
        val d = "${'$'}"
        val dir = path.substringBeforeLast('/')
        val writer = if (decodeBase64) "base64 -d" else "cat"
        val chown = "chown ${d}(stat -c '%u:%g' $WALLET_DATA 2>/dev/null)"
        // Note: shell ${d}t must be written as "${d}t" so Kotlin does not read "$t" as a variable.
        return "mkdir -p '$dir' && ($chown '$dir' 2>/dev/null || true) && " +
            "t='$path.tmp.$d$d' && { $writer > \"${d}t\" && ($chown \"${d}t\" 2>/dev/null || true) && " +
            "chmod 0644 \"${d}t\" && mv -f \"${d}t\" '$path'; } || { rm -f \"${d}t\"; exit 1; }"
    }

    /** Writes UTF-8 text atomically (temp file + rename); large configs get a longer timeout. */
    fun writeText(path: String, content: String, timeoutSeconds: Long = 30): Result =
        run(
            atomicWriteCommand(path, decodeBase64 = false),
            timeoutSeconds = timeoutSeconds,
            stdin = content.toByteArray(Charsets.UTF_8),
        )

    /** Decodes Base64 on the device and atomically writes binary bytes; used for artwork PNG files. */
    fun writeBase64(path: String, base64: String, timeoutSeconds: Long = 60): Result =
        run(
            atomicWriteCommand(path, decodeBase64 = true),
            timeoutSeconds = timeoutSeconds,
            stdin = base64.toByteArray(Charsets.US_ASCII),
        )

    fun appendText(path: String, content: String): Result =
        run("mkdir -p '${path.substringBeforeLast('/')}' && cat >> '$path'", stdin = content.toByteArray(Charsets.UTF_8))

    /** Entry names directly inside [dir]; empty when the directory does not exist. */
    fun list(dir: String): List<String> = run("ls -1 '$dir' 2>/dev/null").stdout
        .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

    fun delete(path: String): Result = run("rm -f '$path'")

    /**
     * Reads several text files in ONE root shell invocation. Every section is framed by a marker
     * line starting with U+0001, a byte that cannot appear raw inside JSON text, so file contents
     * can never be mistaken for a marker. One entry per path (null when the file is missing);
     * returns null when the root command itself failed.
     */
    fun readTexts(paths: List<String>, timeoutSeconds: Long = 15): List<String?>? {
        if (paths.isEmpty()) return emptyList()
        val nonce = java.lang.Long.toString(System.nanoTime(), 36)
        val marker = "\u0001wc$nonce:"
        val command = buildString {
            for ((index, path) in paths.withIndex()) {
                val quoted = path.replace("'", "'\\''")
                // Only files that really exist emit a section, so a missing file leaves no marker
                // and is reported as null instead of an empty string.
                append("if [ -f '")
                append(quoted)
                append("' ]; then printf '\\001wc$nonce:$index\\n'; cat '")
                append(quoted)
                append("' 2>/dev/null; printf '\\n'; fi; ")
            }
        }
        val result = run(command, timeoutSeconds)
        if (!result.ok) return null
        val out = result.stdout
        val values = arrayOfNulls<String>(paths.size)
        for (index in paths.indices) {
            val head = "$marker$index\n"
            val start = out.indexOf(head)
            if (start < 0) continue
            val contentStart = start + head.length
            val next = out.indexOf(marker, contentStart)
            val contentEnd = if (next >= 0) next - 1 else out.length - 1
            if (contentEnd < contentStart) return null
            values[index] = out.substring(contentStart, contentEnd)
        }
        return values.toList()
    }

    /** Validates the 8-byte PNG signature via head | base64 (toybox is present on Android). */
    fun isPng(path: String): Boolean = run(
        "test -f '$path' && [ \"${'$'}(head -c 8 '$path' | base64 2>/dev/null)\" = 'iVBORw0KGgo=' ] && echo yes",
    ).stdout.trim() == "yes"

    fun forceStopWallet(): Result = run("am force-stop $WALLET_PACKAGE")

    fun hasRoot(): Boolean = run("id -u").stdout.trim() == "0"
}
