package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.root.RootShell
import com.uuapi.walletcanvas.core.state.BridgeStore

/** The single decision point shared by all hook sites. Returns a file:// URI or null to pass through. */
class ArtworkResponder(private val bridge: BridgeStore) {
    fun resolve(artUrl: String, context: String = "unknown"): String? {
        if (artUrl.isBlank() || !artUrl.startsWith("http")) return null
        val config = bridge.readConfig()
        val key = ArtworkKeys.sha256(artUrl)
        bridge.appendSeen(SeenEntry(url = artUrl, sha256 = key, context = context))

        // F2: global privacy / demo override beats every per-card mapping.
        if (config.globalMode == "privacy" || config.globalMode == "demo") {
            val special = "${RootShell.BRIDGE_DIR}/artworks/__${config.globalMode}.png"
            return "file://$special".takeIf { bridge.existsAbsolute(special) }
        }

        val card = config.cards[key] ?: return null
        if (!card.enabled) return null
        val designId = when (context) {
            "tap", "quickdraw" -> card.tapDesignId ?: card.listDesignId
            else -> card.listDesignId
        } ?: return null
        val spec = config.designs[designId] ?: return null
        val hash = ArtworkKeys.sha256("$designId:${spec.updatedAt}")
        return bridge.artworkFileUri(hash)
    }
}
