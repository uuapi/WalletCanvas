package com.uuapi.walletcanvas.ui

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import java.util.concurrent.Executors

/**
 * Quick Settings tile: one tap toggles the global privacy card mode (and restarts Wallet).
 * Root work runs on a single background thread; tile updates are posted back to the main looper.
 */
class PrivacyTileService : TileService() {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "walletcanvas-tile").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        executor.execute {
            // readConfigOrNull distinguishes "config unreadable" from "privacy off".
            val config = runCatching { BridgeStore(BridgeStore.RootFs()).readConfigOrNull() }.getOrNull()
            if (config == null) renderUnavailable() else render(config.globalMode == "privacy")
        }
    }

    override fun onClick() {
        super.onClick()
        executor.execute {
            runCatching {
                val bridge = BridgeStore(BridgeStore.RootFs())
                val coordinator = ArtworkCoordinator(bridge, StateStore(applicationContext))
                // Unreadable config: skip the tap instead of guessing the current mode.
                val mode = bridge.readConfigOrNull()
                if (mode != null) {
                    val next = if (mode.globalMode == "privacy") "normal" else "privacy"
                    val result = coordinator.setGlobalMode(next)
                    if (result.ok) render(next == "privacy")
                }
            }
        }
    }

    private fun render(privacy: Boolean) {
        mainHandler.post {
            val tile = qsTile ?: return@post
            tile.state = if (privacy) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = getString(if (privacy) R.string.tile_privacy_on else R.string.tile_privacy_off)
            tile.updateTile()
        }
    }

    private fun renderUnavailable() {
        mainHandler.post {
            val tile = qsTile ?: return@post
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = getString(R.string.tile_privacy_failed)
            tile.updateTile()
        }
    }
}
