package com.uuapi.walletcanvas.core.discovery

import android.net.Uri
import com.uuapi.walletcanvas.core.model.CardKey
import com.uuapi.walletcanvas.core.model.CardKind
import java.security.MessageDigest

object ArtworkKeys {
    private const val HEX = "0123456789abcdef"

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
        }
    }

    /** Retain size-related query parameters only, dropping volatile tokens/timestamps. */
    fun canonicalize(url: String): String {
        val uri = Uri.parse(url) ?: return url
        val keep = setOf("w", "h", "s", "sz", "size")
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.orEmpty().sorted().forEach { name ->
            if (name in keep) {
                uri.getQueryParameters(name).orEmpty().forEach { builder.appendQueryParameter(name, it) }
            }
        }
        return builder.build().toString()
    }

    fun cardKey(url: String): CardKey = CardKey(
        urlSha256 = sha256(url),
        canonicalUrl = canonicalize(url),
        kind = guessKind(url),
    )

    private fun guessKind(url: String): CardKind = when {
        url.contains("transit", true) || url.contains("ipass", true) || url.contains("octopus", true) -> CardKind.TRANSIT
        url.contains("ticket", true) || url.contains("boarding", true) || url.contains("event", true) -> CardKind.PASS
        else -> CardKind.PAYMENT
    }
}

/** Resolves an artwork URL against known keys, historical aliases and perceptual similarity. */
class CardIdentityResolver {
    private val aliasByCanonical = mutableMapOf<String, String>()

    fun rememberAlias(url: String, primarySha256: String) {
        aliasByCanonical[ArtworkKeys.canonicalize(url)] = primarySha256
    }

    fun resolve(url: String, knownKeys: Set<String>): String? {
        val direct = ArtworkKeys.sha256(url)
        if (direct in knownKeys) return direct
        aliasByCanonical[ArtworkKeys.canonicalize(url)]?.let { if (it in knownKeys) return it }
        // Fallback: match by URL prefix up to the query string, tolerating signed query changes.
        val prefix = url.substringBefore('?')
        return knownKeys.firstOrNull { key ->
            aliasByCanonical.any { (canonical, sha) -> sha == key && canonical.substringBefore('?') == prefix }
        }
    }
}
