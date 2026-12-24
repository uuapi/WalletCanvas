package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.root.RootShell
import com.uuapi.walletcanvas.core.state.BridgeStore
import java.util.concurrent.atomic.AtomicInteger

/**
 * The single decision point shared by all hook sites. Returns a file:// URI or null to pass through.
 *
 * Runs on Wallet's image-loading path, so it keeps a cached config snapshot (invalidated by the
 * file stamp), coalesces repeated observations of the same URL, and never compacts seen.json on
 * every call.
 */
class ArtworkResponder(private val bridge: BridgeStore) {
    @Volatile private var cachedConfig: BridgeConfig? = null
    @Volatile private var cachedStamp: String? = null
    private val recentSeen = LinkedHashMap<String, Long>(128, 0.75f, true)
    private val observeCount = AtomicInteger()

    fun resolve(artUrl: String, context: String = "unknown"): String? {
        if (artUrl.isBlank() || !artUrl.startsWith("http")) return null

        // Card identity is based on the canonical URL so rotated signed tokens keep mapping to
        // the same card; raw-key lookups stay supported for mappings written by older builds.
        val canonical = ArtworkKeys.canonicalize(artUrl)
        val key = ArtworkKeys.sha256(canonical)
        val rawKey = ArtworkKeys.sha256(artUrl)
        val config = currentConfig()
        recordSeen(artUrl, key, context)

        // F2: global privacy / demo override beats every per-card mapping.
        if (config.globalMode == "privacy" || config.globalMode == "demo") {
            val special = "${RootShell.BRIDGE_DIR}/artworks/__${config.globalMode}.png"
            return "file://$special".takeIf { bridge.existsAbsolute(special) }
        }

        val card = config.cards[key] ?: config.cards[rawKey]
        val designId = when {
            card != null -> {
                if (!card.enabled) return null
                when (context) {
                    "tap", "quickdraw" -> card.tapDesignId ?: card.listDesignId
                    else -> card.listDesignId
                }
            }
            // Auto-skin fallback applies only to user-configured hook sites: the experimental
            // Glide/Coil auto hook sees every image in Wallet, not just card art.
            config.autoSkinNewCards && context != "auto" ->
                config.designs.keys.firstOrNull { it.startsWith("builtin_") }
            else -> null
        } ?: return null
        val spec = config.designs[designId] ?: return null
        val hash = ArtworkKeys.sha256("$designId:${spec.updatedAt}")
        return bridge.artworkFileUri(hash)
    }

    private fun currentConfig(): BridgeConfig {
        val stamp = bridge.configStamp()
        val cached = cachedConfig
        if (cached != null && stamp != null && stamp == cachedStamp) return cached
        val fresh = bridge.readConfig()
        cachedConfig = fresh
        cachedStamp = stamp
        return fresh
    }

    private fun recordSeen(url: String, key: String, context: String) {
        val now = System.currentTimeMillis()
        val dedupeKey = "$key|$context"
        synchronized(recentSeen) {
            val last = recentSeen[dedupeKey]
            if (last != null && now - last < SEEN_COOLDOWN_MS) return
            recentSeen[dedupeKey] = now
            if (recentSeen.size > 256) {
                val iterator = recentSeen.entries.iterator()
                while (iterator.hasNext() && recentSeen.size > 128) {
                    val entry = iterator.next()
                    if (now - entry.value > SEEN_COOLDOWN_MS) iterator.remove() else break
                }
            }
        }
        bridge.appendSeen(SeenEntry(url = url, sha256 = key, context = context, seenAt = now))
        if (observeCount.incrementAndGet() % SEEN_COMPACT_INTERVAL == 0) {
            bridge.compactSeen()
        }
    }

    private companion object {
        const val SEEN_COOLDOWN_MS = 10 * 60 * 1000L
        const val SEEN_COMPACT_INTERVAL = 64
    }
}
