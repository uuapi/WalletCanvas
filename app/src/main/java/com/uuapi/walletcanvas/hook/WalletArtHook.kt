package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.state.BridgeStore
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Config-driven URL-entry hook installer. Real obfuscated signatures are supplied through
 *  config.json (M0 on-device probe), so Wallet updates need no APK rebuild. */
object WalletArtHook {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "walletcanvas-hook").apply { isDaemon = true }
    }

    fun install(base: XposedInterface, classLoader: ClassLoader, walletVersion: String) {
        val bridge = BridgeStore(BridgeStore.LocalFs())
        bridge.writeStatus(StatusInfo(state = "loading", walletVersion = walletVersion, lastUpdate = System.currentTimeMillis()))
        val responder = ArtworkResponder(bridge)

        executor.execute {
            val start = System.nanoTime()
            runCatching {
                val config = bridge.readConfig()
                val specs = config.hookSignatures.filter { it.enabled }
                var installed = 0
                for (spec in specs) {
                    val method = findMethod(classLoader, spec) ?: continue
                    runCatching {
                        base.hook(method).intercept { chain ->
                            intercept(chain, spec, responder)
                        }
                        installed++
                    }.onFailure { t ->
                        bridge.writeStatus(StatusInfo(
                            state = "loading", walletVersion = walletVersion,
                            hookSites = installed, lastUpdate = System.currentTimeMillis(),
                            message = "hook ${spec.className}.${spec.methodName}: ${t.message}",
                        ))
                    }
                }
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                bridge.writeStatus(StatusInfo(
                    state = if (installed > 0) "active" else "failed",
                    walletVersion = walletVersion,
                    hookSites = installed,
                    lastUpdate = System.currentTimeMillis(),
                    message = if (installed > 0) "已挂载 $installed 个卡面入口 ($elapsedMs ms)"
                    else "未找到可用卡面入口，请在 M0 探针中填写 hookSignatures",
                ))
            }.onFailure { t ->
                bridge.writeStatus(StatusInfo(
                    state = "failed", walletVersion = walletVersion,
                    lastUpdate = System.currentTimeMillis(),
                    message = t.message ?: t.toString(),
                ))
            }
        }
    }

    private fun findMethod(classLoader: ClassLoader, spec: HookSignatureSpec): Method? {
        val clazz = runCatching { classLoader.loadClass(spec.className) }.getOrNull() ?: return null
        return clazz.declaredMethods.firstOrNull { m ->
            m.name == spec.methodName &&
                (spec.parameterTypes.isEmpty() || m.parameterTypes.joinToString(",") == spec.parameterTypes.joinToString(","))
        }
    }

    private fun intercept(
        chain: XposedInterface.Chain,
        spec: HookSignatureSpec,
        responder: ArtworkResponder,
    ): Any? {
        val args = chain.args.toTypedArray()
        if (spec.replaceMode == "result") {
            val original = runCatching { chain.proceed() }.getOrNull()
            val url = original as? String ?: return original
            return responder.resolve(url, contextOf(chain)) ?: original
        }
        if (spec.urlArgIndex < args.size) {
            val candidate = args[spec.urlArgIndex]
            val url = asHttpUrl(candidate)
            if (url != null) {
                val replacement = responder.resolve(url, contextOf(chain))
                if (replacement != null) {
                    args[spec.urlArgIndex] = adaptArg(candidate, replacement)
                    return chain.proceed(args)
                }
            }
        }
        // Also record URLs seen in any other String argument without changing call semantics.
        args.forEachIndexed { idx, arg ->
            if (idx == spec.urlArgIndex) return@forEachIndexed
            val url = asHttpUrl(arg) ?: return@forEachIndexed
            val replacement = responder.resolve(url, contextOf(chain))
            if (replacement != null) {
                args[idx] = adaptArg(arg, replacement)
                return chain.proceed(args)
            }
        }
        return chain.proceed()
    }

    private fun asHttpUrl(value: Any?): String? = when (value) {
        is String -> value.takeIf { it.startsWith("http") }
        is CharSequence -> value.toString().takeIf { it.startsWith("http") }
        else -> null
    }

    private fun adaptArg(original: Any?, replacement: String): Any {
        if (original is String) return replacement
        // Handles GlideUrl-like models exposing a single String constructor.
        val ctor = runCatching { original?.javaClass?.getConstructor(String::class.java) }.getOrNull()
        if (ctor != null) return runCatching { ctor.newInstance(replacement) }.getOrDefault(replacement)
        return replacement
    }

    private fun contextOf(chain: XposedInterface.Chain): String {
        val name = chain.executable.declaringClass.name
        return when {
            name.contains("quick", true) || name.contains("tap", true) -> "tap"
            name.contains("cache", true) -> "cache"
            else -> "list"
        }
    }
}
