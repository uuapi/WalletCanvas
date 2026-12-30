package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import androidx.core.net.toUri
import com.uuapi.walletcanvas.core.state.BridgeStore
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit

/** URL-entry hook installer. When autoImageLoaderHook is enabled (the default) the image
 *  request builder is located by the runtime dex-structure probe, so R8 renames need no config
 *  edit; an explicit hookSignatures list from config.json is installed as a fallback. */
object WalletArtHook {
    private val suggestionLock = Any()
    private val suggestions = linkedSetOf<HookSignatureSpec>()

    fun install(base: XposedInterface, classLoader: ClassLoader, walletVersion: String) {
        val bridge = BridgeStore(BridgeStore.LocalFs())
        // Merge into the previous status instead of overwriting it: the check / replace counters and
        // last resolved URL accumulate across Wallet restarts, while site lists describe this run.
        val wrote = bridge.updateStatus {
            it.copy(
                state = "loading",
                walletVersion = walletVersion,
                hookSites = 0,
                replaceSites = 0,
                message = "",
                autoSites = emptyList(),
                lastUpdate = System.currentTimeMillis(),
            )
        }
        android.util.Log.i("WalletCanvas", "install start, status written=$wrote, version=$walletVersion")
        val responder = ArtworkResponder(bridge)

        // Hooks are installed synchronously inside onPackageReady: Wallet starts loading its first
        // card art right after the package is ready, so deferring this to a background thread
        // would let the first screen slip through unskinned.
        val start = System.nanoTime()
        try {
            val config = bridge.readConfig()
            val manual = config.hookSignatures.filter { it.enabled }
            var auto: List<HookSignatureSpec> = emptyList()
            if (config.autoImageLoaderHook) {
                val walletStamp = AutoHookSites.walletStamp(classLoader)
                val cache = bridge.readAutoHooksCache()
                // The cache is keyed on the Wallet build fingerprint (APK path + mtime + size).
                // A matching stamp is trusted as is — including an empty site list, which records
                // that this build was already probed and nothing matched, so the dex scan is not
                // repeated on every launch. A Wallet update changes the stamp and forces a rescan.
                val reusable: List<HookSignatureSpec>? = when {
                    cache == null -> null
                    walletStamp != null && cache.walletStamp == walletStamp -> {
                        android.util.Log.i("WalletCanvas", "auto probe: reusing ${cache.sites.size} cached site(s)")
                        cache.sites
                    }
                    walletStamp == null -> {
                        // No fingerprint available: validate each cached site by reflection.
                        val valid = cache.sites.filter { AutoHookSites.resolves(classLoader, it) }
                        if (cache.sites.isNotEmpty() && valid.size == cache.sites.size) {
                            android.util.Log.i("WalletCanvas", "auto probe: reusing ${valid.size} cached site(s)")
                            valid
                        } else {
                            null
                        }
                    }
                    else -> null
                }
                val structural = reusable ?: run {
                    val stale = cache?.sites?.size ?: 0
                    android.util.Log.i(
                        "WalletCanvas",
                        if (stale > 0) "auto probe: Wallet build changed, rescanning (cached $stale site(s))"
                        else "auto probe: scanning Wallet build",
                    )
                    // Only a completed scan is a verdict about this Wallet build; if the probe
                    // throws, nothing is cached so the next launch tries again.
                    val detected = runCatching { AutoHookSites.probe(classLoader) }.getOrElse { t ->
                        android.util.Log.w("WalletCanvas", "auto probe failed", t)
                        null
                    }
                    if (detected != null) bridge.writeAutoHooks(detected, walletStamp)
                    detected.orEmpty()
                }
                auto = (AutoHookSites.candidates() + structural)
                    .filterNot { candidate -> manual.any { AutoHookSites.sameSignature(it, candidate) } }
                    .distinctBy { AutoHookSites.key(it) }
                if (auto.isNotEmpty()) {
                    android.util.Log.i("WalletCanvas", "auto probe sites: " + auto.joinToString(", ") { AutoHookSites.key(it) })
                }
            }
            var configured = 0
            var automatic = 0
            var observers = 0
            var lastError: String? = null
            val mountedAuto = mutableListOf<HookSignatureSpec>()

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
                    when {
                        spec.replaceMode == "observe" -> observers++
                        spec.context == "auto" -> {
                            automatic++
                            mountedAuto += spec
                        }
                        else -> configured++
                    }
                    android.util.Log.i("WalletCanvas", "site hooked: ${spec.className}#${spec.methodName}(${spec.parameterTypes.joinToString(",")}) mode=${spec.replaceMode} ctx=${spec.context}")
                }.onFailure { t ->
                    lastError = "${spec.className}.${spec.methodName}: ${t.message}"
                    android.util.Log.w("WalletCanvas", "site hook failed: ${spec.className}#${spec.methodName}", t)
                }
            }

            // Only sites in arg/result mode can swap artwork. The passive Uri.parse observer
            // records URLs for diagnosis but must never make the module look "active".
            val replaceSites = configured + automatic
            val total = replaceSites + observers
            val unconfigured = manual.isEmpty() && !config.autoImageLoaderHook
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            val message = when {
                replaceSites > 0 -> buildString {
                    append("已挂载 $replaceSites 个卡面入口（配置 $configured · 自动 $automatic，${elapsedMs} ms）")
                    if (observers > 0) append("；另有 $observers 个观察位点")
                    lastError?.let { append("；部分失败：$it") }
                }
                observers > 0 ->
                    "仅挂载 $observers 个观察位点（只记录 URL，不会替换卡面）；请开启自动探测，或手动填写 hookSignatures"
                unconfigured ->
                    "尚未配置卡面入口：请手动填写 hookSignatures，或在设置中开启自动探测"
                else ->
                    "未找到可用卡面入口：已尝试配置 ${manual.size} 个、自动 ${auto.size} 个" +
                        (lastError?.let { "；$it" } ?: "")
            }
            val state = when {
                replaceSites > 0 -> "active"
                observers > 0 -> "observing"
                unconfigured -> "unconfigured"
                else -> "failed"
            }
            // Merge into the existing status so counters/suggestions written while hooks were
            // being installed (or by a previous process still flushing) are not clobbered.
            bridge.updateStatus {
                it.copy(
                    state = state,
                    walletVersion = walletVersion,
                    hookSites = total,
                    replaceSites = replaceSites,
                    lastUpdate = System.currentTimeMillis(),
                    message = message,
                    autoSites = if (config.autoImageLoaderHook) mountedAuto.toList() else emptyList(),
                )
            }
        } catch (t: Throwable) {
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
            // Let exceptions from the original method propagate unchanged: swallowing them into
            // null would alter Wallet's control flow on error paths.
            val original = chain.proceed()
            val url = original as? String ?: return original
            val replacement = responder.resolve(url, context)
            if (replacement != null && AutoHookSites.isBuiltinCandidate(spec)) {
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
                if (AutoHookSites.isBuiltinCandidate(spec)) captureSuggestion(chain, classLoader, bridge)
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
        is android.net.Uri -> value.toString().takeIf { it.startsWith("http") }
        else -> null
    }

    /**
     * Converts a replacement file URI to the original parameter type. Returns null when no safe
     * adaptation exists so the caller passes the original argument through instead of risking a
     * ClassCastException inside Wallet.
     */
    private fun adaptArg(original: Any?, replacement: String): Any? {
        if (original is String) return replacement
        // Image loaders (Glide's model setter) also accept Uri models; Uri has no public String constructor.
        if (original is android.net.Uri) return runCatching { replacement.toUri() }.getOrNull()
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
