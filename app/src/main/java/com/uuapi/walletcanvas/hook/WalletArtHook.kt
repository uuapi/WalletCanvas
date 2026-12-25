package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.state.BridgeStore
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Config-driven URL-entry hook installer. Real obfuscated signatures are supplied through
 *  config.json (M0 on-device probe), so Wallet updates need no APK rebuild. When
 *  autoImageLoaderHook is enabled, well-known Glide/Coil entry points are tried as well. */
object WalletArtHook {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "walletcanvas-hook").apply { isDaemon = true }
    }
    private val suggestionLock = Any()
    private val suggestions = linkedSetOf<HookSignatureSpec>()

    fun install(base: XposedInterface, classLoader: ClassLoader, walletVersion: String) {
        val bridge = BridgeStore(BridgeStore.LocalFs())
        val wrote = bridge.writeStatus(StatusInfo(state = "loading", walletVersion = walletVersion, lastUpdate = System.currentTimeMillis()))
        android.util.Log.i("WalletCanvas", "install start, status written=$wrote, version=$walletVersion")
        val responder = ArtworkResponder(bridge)

        executor.execute {
            val start = System.nanoTime()
            runCatching {
                val config = bridge.readConfig()
                val manual = config.hookSignatures.filter { it.enabled }
                val auto = if (config.autoImageLoaderHook) {
                    AutoHookSites.candidates().filterNot { candidate ->
                        manual.any { AutoHookSites.sameSignature(it, candidate) }
                    }
                } else {
                    emptyList()
                }
                var configured = 0
                var automatic = 0
                var lastError: String? = null

                for (spec in manual + auto) {
                    val method = findMethod(classLoader, spec)
                    if (method == null) {
                        android.util.Log.i("WalletCanvas", "site not found: ${spec.className}#${spec.methodName}(${spec.parameterTypes.joinToString(",")})")
                        continue
                    }
                    runCatching {
                        base.hook(method).intercept { chain ->
                            intercept(chain, spec, responder, bridge, classLoader)
                        }
                        if (spec.context == "auto") automatic++ else configured++
                        android.util.Log.i("WalletCanvas", "site hooked: ${spec.className}#${spec.methodName}(${spec.parameterTypes.joinToString(",")}) ctx=${spec.context}")
                    }.onFailure { t ->
                        lastError = "${spec.className}.${spec.methodName}: ${t.message}"
                        android.util.Log.w("WalletCanvas", "site hook failed: ${spec.className}#${spec.methodName}", t)
                    }
                }

                val total = configured + automatic
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                val message = when {
                    total > 0 -> buildString {
                        append("已挂载 $total 个卡面入口（配置 $configured · 自动 $automatic，${elapsedMs} ms）")
                        lastError?.let { append("；部分失败：$it") }
                    }
                    config.autoImageLoaderHook ->
                        "未找到可用卡面入口：请配置 hookSignatures，或确认 Wallet 使用 Glide/Coil"
                    else ->
                        "未找到可用卡面入口，请在 M0 探针中填写 hookSignatures"
                }
                // Merge into the existing status so counters/suggestions written while hooks were
                // being installed (or by a previous process still flushing) are not clobbered.
                bridge.updateStatus {
                    it.copy(
                        state = if (total > 0) "active" else "failed",
                        walletVersion = walletVersion,
                        hookSites = total,
                        lastUpdate = System.currentTimeMillis(),
                        message = message,
                    )
                }
            }.onFailure { t ->
                bridge.updateStatus {
                    it.copy(
                        state = "failed",
                        walletVersion = walletVersion,
                        lastUpdate = System.currentTimeMillis(),
                        message = t.message ?: t.toString(),
                    )
                }
            }
        }
    }

    private fun findMethod(classLoader: ClassLoader, spec: HookSignatureSpec): Method? {
        val clazz = try {
            classLoader.loadClass(spec.className)
        } catch (t: Throwable) {
            android.util.Log.i("WalletCanvas", "class not present: ${spec.className} (${t.javaClass.simpleName})")
            return null
        }
        val found = clazz.declaredMethods.firstOrNull { m ->
            m.name == spec.methodName &&
                (spec.parameterTypes.isEmpty() ||
                    m.parameterTypes.joinToString(",") { it.name } == spec.parameterTypes.joinToString(","))
        }
        if (found == null) {
            val overloads = clazz.declaredMethods.filter { it.name == spec.methodName }
                .map { it.parameterTypes.joinToString(",") { p -> p.name } }
            android.util.Log.i("WalletCanvas", "no matching overload on ${spec.className}#${spec.methodName}; declared=$overloads")
        }
        return found
    }

    private fun intercept(
        chain: XposedInterface.Chain,
        spec: HookSignatureSpec,
        responder: ArtworkResponder,
        bridge: BridgeStore,
        classLoader: ClassLoader,
    ): Any? {
        val args = chain.args.toTypedArray()
        val context = contextOf(chain, spec)
        if (spec.replaceMode == "observe") {
            // Passive diagnostics: record http(s) arguments in seen.json and always pass through.
            val indexed = args.getOrNull(spec.urlArgIndex)
            val url = asHttpUrl(indexed) ?: args.firstNotNullOfOrNull { asHttpUrl(it) }
            if (url != null) responder.observe(url, context)
            return chain.proceed()
        }
        if (spec.replaceMode == "result") {
            val original = runCatching { chain.proceed() }.getOrNull()
            val url = original as? String ?: return original
            val replacement = responder.resolve(url, context)
            if (replacement != null && spec.context == "auto") {
                captureSuggestion(chain, classLoader, bridge)
            }
            return replacement ?: original
        }
        if (spec.urlArgIndex < args.size) {
            val candidate = args[spec.urlArgIndex]
            val url = asHttpUrl(candidate)
            if (url != null) {
                val replacement = responder.resolve(url, context)
                if (replacement == null) return chain.proceed()
                val adapted = adaptArg(candidate, replacement) ?: return chain.proceed()
                if (spec.context == "auto") captureSuggestion(chain, classLoader, bridge)
                args[spec.urlArgIndex] = adapted
                return chain.proceed(args)
            }
        }
        // The configured index was not a URL: scan the remaining arguments, but only replace
        // when the value can be adapted to the original parameter type.
        args.forEachIndexed { idx, arg ->
            if (idx == spec.urlArgIndex) return@forEachIndexed
            val url = asHttpUrl(arg) ?: return@forEachIndexed
            val replacement = responder.resolve(url, context) ?: return@forEachIndexed
            val adapted = adaptArg(arg, replacement) ?: return@forEachIndexed
            args[idx] = adapted
            return chain.proceed(args)
        }
        return chain.proceed()
    }

    private fun asHttpUrl(value: Any?): String? = when (value) {
        is String -> value.takeIf { it.startsWith("http") }
        else -> null
    }

    /**
     * Converts a replacement file URI to the original parameter type. Returns null when no safe
     * adaptation exists so the caller passes the original argument through instead of risking a
     * ClassCastException inside Wallet.
     */
    private fun adaptArg(original: Any?, replacement: String): Any? {
        if (original is String) return replacement
        val ctor = runCatching { original?.javaClass?.getConstructor(String::class.java) }.getOrNull()
            ?: return null
        return runCatching { ctor.newInstance(replacement) }.getOrNull()
    }

    private fun contextOf(chain: XposedInterface.Chain, spec: HookSignatureSpec): String {
        if (spec.context.isNotBlank()) return spec.context
        val name = chain.executable.declaringClass.name
        return when {
            name.contains("quick", true) || name.contains("tap", true) -> "tap"
            name.contains("cache", true) -> "cache"
            else -> "list"
        }
    }

    /**
     * Runtime site recommendation: when an auto-detected Glide/Coil hook resolves a mapped card
     * URL, walk the current call stack to find the Wallet frame that handed the URL to the image
     * loader and record its method signature as a suggested hook site in status.json.
     */
    private fun captureSuggestion(chain: XposedInterface.Chain, classLoader: ClassLoader, bridge: BridgeStore) {
        val walletPrefix = "com.google.android.apps.walletnfcrel"
        val frames = runCatching { Thread.currentThread().stackTrace }.getOrNull() ?: return
        for (frame in frames) {
            val className = frame.className
            if (!className.startsWith(walletPrefix)) continue
            val clazz = runCatching { Class.forName(className, false, classLoader) }.getOrNull() ?: continue
            val methods = clazz.declaredMethods.filter { it.name == frame.methodName }
            if (methods.isEmpty()) continue
            val chosen = methods.firstOrNull { m -> m.parameterTypes.any { it == String::class.java } }
                ?: methods.firstOrNull() ?: continue
            val params = chosen.parameterTypes.map { it.name }
            val urlIndex = chosen.parameterTypes.indexOfFirst { it == String::class.java }.coerceAtLeast(0)
            val candidate = HookSignatureSpec(
                className = className,
                methodName = chosen.name,
                parameterTypes = params,
                urlArgIndex = urlIndex,
                replaceMode = "arg",
                enabled = true,
                context = "list",
            )
            var added = false
            synchronized(suggestionLock) {
                if (suggestions.size < 3 && suggestions.none { AutoHookSites.sameSignature(it, candidate) }) {
                    suggestions.add(candidate)
                    added = true
                }
            }
            if (added) {
                val snapshot = synchronized(suggestionLock) { suggestions.toList() }
                runCatching { bridge.updateStatus { it.copy(suggestedSites = snapshot) } }
            }
            return
        }
    }
}
