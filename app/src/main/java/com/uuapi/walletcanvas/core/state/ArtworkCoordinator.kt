package com.uuapi.walletcanvas.core.state

import android.graphics.Bitmap
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.root.RootShell
import java.io.ByteArrayOutputStream
import java.util.Base64

/** Single write entrance: compiles design -> publishes to bridge -> restarts Wallet. */
class ArtworkCoordinator(
    private val bridge: BridgeStore,
    private val state: StateStore,
) {
    private val lock = Any()

    fun saveDesign(spec: DesignSpec): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val next = config.copy(designs = config.designs + (spec.id to spec))
        val ok = bridge.writeConfig(next)
        if (ok) state.addEvent(TimelineKind.STATUS, "已保存设计「${spec.name}」")
        ApplyResult(ok, if (ok) "设计已保存" else "写入共享配置失败，请检查 root 权限")
    }

    fun apply(cardKey: String, designId: String, slot: String = "list"): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到设计 $designId")
        val compiled = compile(spec)
        // Deterministic from DesignSpec alone so the hook process computes the identical hash.
        val hash = ArtworkKeys.sha256("$designId:${spec.updatedAt}")
        val bytes = ByteArrayOutputStream().use { out ->
            compiled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        val encoded = Base64.getEncoder().encodeToString(bytes)
        if (!bridge.writeArtworkBase64(hash, encoded)) {
            return ApplyResult(false, "写入卡面图片失败，请检查 root 权限")
        }
        val previous = config.cards[cardKey]
        val nextDesign = CardDesign(
            cardKey = cardKey,
            listDesignId = if (slot == "list") designId else previous?.listDesignId,
            tapDesignId = if (slot == "tap") designId else previous?.tapDesignId,
            enabled = true,
            revision = (previous?.revision ?: 0L) + 1,
        )
        val next = config.copy(cards = config.cards + (cardKey to nextDesign))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入映射失败")
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.APPLY, "已应用设计「${spec.name}」", "卡片 $cardKey · $slot")
        ApplyResult(true, "已应用，正在重启 Wallet", nextDesign.revision)
    }

    fun restore(cardKey: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val next = config.copy(cards = config.cards - cardKey)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入映射失败")
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.RESTORE, "已还原卡片原图", cardKey)
        ApplyResult(true, "已还原原图")
    }

    fun setGlobalMode(mode: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        if (mode == "privacy" || mode == "demo") writeSpecialArtwork(mode)
        if (!bridge.writeConfig(config.copy(globalMode = mode))) return ApplyResult(false, "写入失败")
        state.privacyMode = mode == "privacy"
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "全局模式切换为 $mode")
        ApplyResult(true, "已切换为 $mode")
    }

    fun saveHookSignatures(signatures: List<HookSignatureSpec>): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        if (!bridge.writeConfig(config.copy(hookSignatures = signatures))) {
            return ApplyResult(false, "写入 Hook 位点失败，请检查 root 权限")
        }
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已更新卡面入口位点", "${signatures.count { it.enabled }} 个启用")
        ApplyResult(true, "已保存位点并重启 Wallet")
    }

    /** Toggles the experimental Glide/Coil auto-detection hook; takes effect after Wallet restarts. */
    fun setAutoImageLoaderHook(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        if (!bridge.writeConfig(config.copy(autoImageLoaderHook = enabled))) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启自动图片加载入口探测" else "已关闭自动图片加载入口探测",
        )
        ApplyResult(true, if (enabled) "已开启，正在重启 Wallet" else "已关闭，正在重启 Wallet")
    }

    /**
     * Enables the hook-side fallback that applies the built-in violet design to any card without
     * an explicit mapping. Ensures the built-in design exists so the hook can find its artwork.
     */
    fun setAutoSkinNewCards(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        var next = config.copy(autoSkinNewCards = enabled)
        if (enabled && next.designs.keys.none { it.startsWith("builtin_") }) {
            val fallback = DesignSpec(
                id = BUILTIN_FALLBACK_ID,
                name = "Violet",
                templateId = "violet",
                sourcePath = null,
            )
            next = next.copy(designs = next.designs + (fallback.id to fallback))
        }
        if (!bridge.writeConfig(next)) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        if (enabled) {
            next.designs[BUILTIN_FALLBACK_ID]?.let { fallback ->
                val hash = ArtworkKeys.sha256("${fallback.id}:${fallback.updatedAt}")
                if (!bridge.existsAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
                    publishArtwork(fallback)
                }
            }
        }
        state.autoSkinNewCards = enabled
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启新卡自动套肤" else "已关闭新卡自动套肤",
        )
        ApplyResult(true, if (enabled) "已开启，正在重启 Wallet" else "已关闭，正在重启 Wallet")
    }

    private fun writeSpecialArtwork(mode: String) {
        val bmp = Bitmap.createBitmap(
            ArtworkComposer.DEFAULT_WIDTH, ArtworkComposer.DEFAULT_HEIGHT, Bitmap.Config.ARGB_8888,
        )
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(if (mode == "privacy") 0xFF262A32.toInt() else 0xFF1E3A5F.toInt())
        if (mode == "demo") {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = bmp.height * 0.14f
                isFakeBoldText = true
            }
            canvas.drawText("DEMO", bmp.width * 0.06f, bmp.height * 0.55f, paint)
        }
        val bytes = ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        bridge.writeArtworkRaw("__$mode.png", Base64.getEncoder().encodeToString(bytes))
    }

    private fun publishArtwork(spec: DesignSpec): Boolean {
        val compiled = compile(spec)
        val hash = ArtworkKeys.sha256("${spec.id}:${spec.updatedAt}")
        val bytes = ByteArrayOutputStream().use { out ->
            compiled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        return bridge.writeArtworkBase64(hash, Base64.getEncoder().encodeToString(bytes))
    }

    private fun compile(spec: DesignSpec): Bitmap {
        // Base image is always reloaded from sourcePath; never compile from a previous output.
        return ArtworkComposer.compose(spec, original = null, namePainter = { canvas, rect ->
            if (spec.showCardName && spec.cardName.isNotBlank()) {
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = rect.height() * 0.055f
                    isFakeBoldText = true
                }
                canvas.drawText(spec.cardName, rect.width() * 0.07f, rect.height() * 0.88f, paint)
            }
        })
    }

    companion object {
        const val BUILTIN_FALLBACK_ID = "builtin_violet"
    }
}
