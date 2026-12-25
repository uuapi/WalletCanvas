package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.model.HookSignatureSpec

/**
 * Well-known image loader entry points tried when `autoImageLoaderHook` is enabled.
 *
 * Google Wallet delegates card art loading to Glide or Coil; hooking those library methods
 * avoids depending on Wallet's own obfuscated classes. Candidates are installed only when the
 * class/method actually exists in the Wallet class loader and the user has not configured the
 * same signature manually.
 */
object AutoHookSites {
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
        // Diagnostic observer: Wallet's own image loader is R8-obfuscated, but every remote
        // artwork URL still passes through android.net.Uri.parse. "observe" only records the URL
        // in seen.json and never rewrites the argument, so it cannot break Wallet's Uri parsing.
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
}
