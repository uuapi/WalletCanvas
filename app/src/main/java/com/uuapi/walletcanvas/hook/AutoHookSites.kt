package com.uuapi.walletcanvas.hook

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.widget.ImageView
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Image-loader entry points tried when auto detection is enabled.
 *
 * Two layers, neither of which hardcodes obfuscated Wallet class names:
 *  1. Well-known library entry points (Glide / Coil) for builds that ship them unrenamed;
 *  2. Runtime structural probe: read the process' own dex files ([DexClasses]), find the fluent
 *     image-request builder by its shape (Object/String model setters returning self + ImageView
 *     target + Bitmap/Drawable setters) and hook its model setters. R8 renames do not matter
 *     because no name is assumed.
 * Plus a passive android.net.Uri.parse observer that records candidate artwork URLs.
 */
object AutoHookSites {
    private const val MAX_CANDIDATES = 8

    fun candidates(): List<HookSignatureSpec> = listOf(
        HookSignatureSpec(
            className = "com.bumptech.glide.RequestBuilder",
            methodName = "load",
            parameterTypes = listOf("java.lang.String"),
            urlArgIndex = 0,
            replaceMode = "arg",
            enabled = true,
            context = "auto",
        ),
        HookSignatureSpec(
            className = "com.bumptech.glide.RequestManager",
            methodName = "load",
            parameterTypes = listOf("java.lang.String"),
            urlArgIndex = 0,
            replaceMode = "arg",
            enabled = true,
            context = "auto",
        ),
        HookSignatureSpec(
            className = "com.bumptech.glide.RequestBuilder",
            methodName = "load",
            parameterTypes = listOf("java.lang.Object"),
            urlArgIndex = 0,
            replaceMode = "arg",
            enabled = true,
            context = "auto",
        ),
        HookSignatureSpec(
            className = "coil.request.ImageRequest\$Builder",
            methodName = "data",
            parameterTypes = listOf("java.lang.Object"),
            urlArgIndex = 0,
            replaceMode = "arg",
            enabled = true,
            context = "auto",
        ),
        HookSignatureSpec(
            className = "coil3.request.ImageRequest\$Builder",
            methodName = "data",
            parameterTypes = listOf("java.lang.Object"),
            urlArgIndex = 0,
            replaceMode = "arg",
            enabled = true,
            context = "auto",
        ),
        // Diagnostic observer: every remote image URL ultimately passes through
        // android.net.Uri.parse. "observe" only records URLs in seen.json and never rewrites the
        // argument, so it cannot break Wallet's Uri parsing.
        HookSignatureSpec(
            className = "android.net.Uri",
            methodName = "parse",
            parameterTypes = listOf("java.lang.String"),
            urlArgIndex = 0,
            replaceMode = "observe",
            enabled = true,
            context = "observe",
        ),
    )

    fun sameSignature(a: HookSignatureSpec, b: HookSignatureSpec): Boolean =
        a.className == b.className &&
            a.methodName == b.methodName &&
            a.parameterTypes.joinToString(",") == b.parameterTypes.joinToString(",")

    fun key(spec: HookSignatureSpec): String =
        "${spec.className}#${spec.methodName}(${spec.parameterTypes.joinToString(",")})"

    /** True for the built-in library candidates (not the observer, not structurally probed sites). */
    fun isBuiltinCandidate(spec: HookSignatureSpec): Boolean =
        spec.replaceMode != "observe" && candidates().any { it.replaceMode != "observe" && sameSignature(it, spec) }

    /**
     * Fingerprint of the Wallet build backing this process: every APK path with its mtime and
     * size. The probe cache is keyed on it, so a Wallet update invalidates both successful and
     * empty (negative) results, while relaunches of the same build skip the dex scan entirely.
     */
    fun walletStamp(classLoader: ClassLoader): String? {
        val parts = runCatching { DexClasses.apkPaths(classLoader) }.getOrDefault(emptyList()).mapNotNull { path ->
            val file = File(path)
            if (file.isFile) "$path:${file.lastModified()}:${file.length()}" else null
        }
        return if (parts.isEmpty()) null else parts.sorted().joinToString("|")
    }

    /** True when the class and exact method signature of [spec] exist in [classLoader]. */
    fun resolves(classLoader: ClassLoader, spec: HookSignatureSpec): Boolean {
        val clazz = runCatching { Class.forName(spec.className, false, classLoader) }.getOrNull() ?: return false
        return runCatching {
            clazz.declaredMethods.any { m ->
                m.name == spec.methodName && m.parameterTypes.map { it.name } == spec.parameterTypes
            }
        }.getOrDefault(false)
    }

    /**
     * Structural probe of the current Wallet build. Returns arg-mode sites on the fluent
     * image-request builder class(es); empty when the process' dex files cannot be read or no
     * class has the expected shape.
     */
    fun probe(classLoader: ClassLoader): List<HookSignatureSpec> {
        val started = System.nanoTime()
        val paths = runCatching { DexClasses.apkPaths(classLoader) }.getOrDefault(emptyList())
        val strict = linkedSetOf<String>()
        val relaxed = linkedSetOf<String>()
        for (path in paths) {
            val found = runCatching { DexClasses.findCandidates(path) }.getOrNull() ?: continue
            strict += found.strict
            relaxed += found.relaxed
        }
        val descriptors = if (strict.isNotEmpty()) strict else relaxed
        val specs = mutableListOf<HookSignatureSpec>()
        var accepted = 0
        for (descriptor in descriptors) {
            if (accepted >= MAX_CANDIDATES) break
            val className = DexClasses.descriptorToName(descriptor) ?: continue
            val clazz = runCatching { Class.forName(className, false, classLoader) }.getOrNull() ?: continue
            if (clazz.isInterface || !Modifier.isPublic(clazz.modifiers) || Modifier.isAbstract(clazz.modifiers)) continue
            val methods = runCatching { clazz.declaredMethods.toList() }.getOrNull() ?: continue
            fun setter(m: Method, param: Class<*>): Boolean =
                !Modifier.isStatic(m.modifiers) && m.parameterCount == 1 &&
                    m.parameterTypes[0] == param && m.returnType.isAssignableFrom(clazz)
            val targetsImage = methods.any { m -> m.parameterTypes.any { it == ImageView::class.java } }
            val hasBitmapOrDrawable = methods.any { setter(it, Bitmap::class.java) || setter(it, Drawable::class.java) }
            if (!targetsImage && !hasBitmapOrDrawable) continue
            val objSetters = methods.filter { setter(it, Any::class.java) }
            val strSetters = methods.filter { setter(it, String::class.java) }
            if (objSetters.isEmpty() || strSetters.isEmpty()) continue
            accepted++
            // Object setters first: they accept both String and Uri models and are the path the
            // String / typed overloads delegate to.
            for (m in objSetters + strSetters) {
                specs += HookSignatureSpec(
                    className = clazz.name,
                    methodName = m.name,
                    parameterTypes = listOf(m.parameterTypes[0].name),
                    urlArgIndex = 0,
                    replaceMode = "arg",
                    enabled = true,
                    context = "auto",
                )
            }
            val names = (objSetters + strSetters).joinToString(",") { it.name + "(" + it.parameterTypes[0].simpleName + ")" }
            android.util.Log.i("WalletCanvas", "auto probe candidate: ${clazz.name} setters=$names")
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        android.util.Log.i(
            "WalletCanvas",
            "auto probe: apks=${paths.size} strict=${strict.size} relaxed=${relaxed.size} sites=${specs.size} in ${elapsedMs} ms",
        )
        return specs.distinctBy { key(it) }
    }
}