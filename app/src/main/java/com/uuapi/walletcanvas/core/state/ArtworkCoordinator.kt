package com.uuapi.walletcanvas.core.state

import android.graphics.Bitmap
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.SkinRule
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

    /** Saves [spec] and applies it to [cardKey] in one step (used by the design editor). */
    fun saveAndApply(cardKey: String, spec: DesignSpec, slot: String = "list"): ApplyResult = synchronized(lock) {
        val saved = saveDesign(spec)
        if (!saved.ok) return saved
        apply(cardKey, spec.id, slot)
    }

    fun apply(cardKey: String, designId: String, slot: String = "list"): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到设计 $designId")
        // Deterministic from DesignSpec (and card key when the accent varies per card) so the
        // hook process computes the identical hash without reading the bitmap.
        if (!publishArtwork(spec, cardKey)) {
            return ApplyResult(false, "写入卡面图片失败，请检查 root 权限")
        }
        val previous = config.cards[cardKey]
        val previousSlot = encodeSlots(previous?.listDesignId, previous?.tapDesignId)
        val history = if (previousSlot != null) {
            (previous?.history.orEmpty() + previousSlot).takeLast(5)
        } else {
            previous?.history.orEmpty()
        }
        val nextDesign = CardDesign(
            cardKey = cardKey,
            listDesignId = if (slot == "list" || slot == "both") designId else previous?.listDesignId,
            tapDesignId = if (slot == "tap" || slot == "both") designId else previous?.tapDesignId,
            enabled = true,
            revision = (previous?.revision ?: 0L) + 1,
            tag = previous?.tag.orEmpty(),
            history = history,
            hidden = previous?.hidden ?: false,
            rotateDesignIds = previous?.rotateDesignIds.orEmpty(),
        )
        val next = config.copy(cards = config.cards + (cardKey to nextDesign))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入映射失败")
        autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.APPLY, "已应用设计「${spec.name}」", "卡片 $cardKey · $slot")
        ApplyResult(true, "已应用，正在重启 Wallet", nextDesign.revision)
    }

    /** Reverts the card to the previous slot mapping recorded in [CardDesign.history]. */
    fun rollback(cardKey: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val card = config.cards[cardKey] ?: return ApplyResult(false, "该卡片没有可回退的历史")
        val last = card.history.lastOrNull() ?: return ApplyResult(false, "该卡片没有可回退的历史")
        val (listId, tapId) = decodeSlots(last)
        val updated = card.copy(
            listDesignId = listId,
            tapDesignId = tapId,
            history = card.history.dropLast(1),
            revision = card.revision + 1,
        )
        val next = config.copy(cards = config.cards + (cardKey to updated))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入映射失败")
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.RESTORE, "已回退到上一个设计", cardKey)
        ApplyResult(true, "已回退并重启 Wallet")
    }

    /** Sets a free-form label on a card mapping (used for search and grouping). */
    fun setCardTag(cardKey: String, tag: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val card = config.cards[cardKey] ?: return ApplyResult(false, "该卡片尚未套用设计")
        val next = config.copy(cards = config.cards + (cardKey to card.copy(tag = tag.trim().take(16))))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入标签失败，请检查 root 权限")
        ApplyResult(true, "标签已保存")
    }

    /** Per-card privacy: hides only this card behind the privacy artwork. */
    fun setCardHidden(cardKey: String, hidden: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val card = config.cards[cardKey]
            ?: return ApplyResult(false, "请先为该卡片套用一次设计")
        if (hidden) {
            val path = "${RootShell.BRIDGE_DIR}/artworks/__privacy.png"
            if (!bridge.existsAbsolute(path)) writeSpecialArtwork("privacy", config.privacyColor)
        }
        val next = config.copy(cards = config.cards + (cardKey to card.copy(hidden = hidden)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        state.addEvent(TimelineKind.STATUS, if (hidden) "已隐藏卡片" else "已取消隐藏卡片", cardKey)
        ApplyResult(true, if (hidden) "此卡已切换为隐私素卡" else "此卡已恢复显示")
    }

    /** Configures per-card daily rotation among the given built-in template ids (empty = off). */
    fun setCardRotation(cardKey: String, templateIds: List<String>): ApplyResult = synchronized(lock) {
        var config = bridge.readConfig()
        val card = config.cards[cardKey]
            ?: return ApplyResult(false, "请先为该卡片套用一次设计")
        val ids = mutableListOf<String>()
        templateIds.filter { it in DesignCatalog.ids }.distinct().forEach { templateId ->
            val id = "builtin_$templateId"
            val ensured = ensureBuiltinDesign(config, id, DesignCatalog.label(templateId), templateId)
            config = ensured.second
            ids += id
        }
        val next = config.copy(cards = config.cards + (cardKey to card.copy(rotateDesignIds = ids)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        ids.forEach { id -> next.designs[id]?.let { publishIfMissing(it) } }
        state.addEvent(
            TimelineKind.STATUS,
            if (ids.isEmpty()) "已关闭卡片轮换" else "已开启卡片轮换",
            "${ids.size} 个设计",
        )
        ApplyResult(true, if (ids.isEmpty()) "已关闭轮换" else "已开启每日轮换（${ids.size} 个设计）")
    }

    /** Enables the `charging` rule: while charging, cards use the built-in aurora design. */
    fun setChargingRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val ensured = ensureBuiltinDesign(config, CHARGING_THEME_ID, "Aurora", "aurora")
        val rules = ensured.second.rules.filterNot { it.trigger == "charging" } +
            SkinRule(trigger = "charging", theme = CHARGING_THEME_ID, enabled = enabled)
        val next = ensured.second.copy(rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        if (enabled) publishIfMissing(ensured.first)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启充电中换肤" else "已关闭充电中换肤")
        ApplyResult(true, if (enabled) "已开启充电中换肤，正在重启 Wallet" else "已关闭充电中换肤，正在重启 Wallet")
    }

    /** Enables the `low_battery` rule: below 20% battery, cards use the built-in midnight design. */
    fun setLowBatteryRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val ensured = ensureBuiltinDesign(config, DARK_THEME_ID, "Midnight", "midnight")
        val rules = ensured.second.rules.filterNot { it.trigger == "low_battery" } +
            SkinRule(trigger = "low_battery", theme = DARK_THEME_ID, enabled = enabled)
        val next = ensured.second.copy(rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        if (enabled) publishIfMissing(ensured.first)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启低电量换肤" else "已关闭低电量换肤")
        ApplyResult(true, if (enabled) "已开启低电量换肤，正在重启 Wallet" else "已关闭低电量换肤，正在重启 Wallet")
    }

    /** Renames a saved design. */
    fun renameDesign(designId: String, newName: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到设计")
        val trimmed = newName.trim().take(24)
        if (trimmed.isEmpty()) return ApplyResult(false, "名称不能为空")
        val next = config.copy(designs = config.designs + (designId to spec.copy(name = trimmed)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        ApplyResult(true, "已重命名为「$trimmed」")
    }

    /** Deletes a design and strips it from every card mapping. */
    fun deleteDesign(designId: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        if (!config.designs.containsKey(designId)) return ApplyResult(false, "找不到设计")
        val updatedCards = config.cards.mapValues { (_, card) ->
            card.copy(
                listDesignId = card.listDesignId?.takeIf { it != designId },
                tapDesignId = card.tapDesignId?.takeIf { it != designId },
                rotateDesignIds = card.rotateDesignIds.filter { it != designId },
                history = card.history.map { entry ->
                    val parts = entry.split('|', limit = 2)
                    val list = parts.getOrNull(0)?.takeIf { it.isNotBlank() && it != designId }.orEmpty()
                    val tap = parts.getOrNull(1)?.takeIf { it.isNotBlank() && it != designId }.orEmpty()
                    "$list|$tap"
                },
            )
        }
        val next = config.copy(designs = config.designs - designId, cards = updatedCards)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已删除设计", designId)
        ApplyResult(true, "已删除设计并清理映射")
    }

    /** Serialises selected (or all) designs as a portable design pack JSON. */
    fun exportDesignPack(designIds: List<String>? = null): String {
        val config = bridge.readConfig()
        val specs = if (designIds == null) config.designs.values.toList()
        else designIds.mapNotNull { config.designs[it] }
        val array = org.json.JSONArray()
        specs.forEach { array.put(BridgeStore.designToJson(it)) }
        return org.json.JSONObject().apply {
            put("walletcanvas.designs", 1)
            put("exportedAt", System.currentTimeMillis())
            put("designs", array)
        }.toString(2)
    }

    /** Merges designs from a design pack JSON; conflicting ids get a numeric suffix. */
    fun importDesignPack(text: String): ApplyResult = synchronized(lock) {
        val parsed = runCatching {
            val root = org.json.JSONObject(text)
            val arr = root.getJSONArray("designs")
            (0 until arr.length()).map { BridgeStore.designFromJson(arr.getJSONObject(it)) }
        }.getOrNull() ?: return ApplyResult(false, "不是有效的设计包文件")
        if (parsed.isEmpty()) return ApplyResult(false, "设计包里没有设计")
        val config = bridge.readConfig()
        val designs = config.designs.toMutableMap()
        var added = 0
        parsed.forEach { spec ->
            val baseId = spec.id.ifBlank { "pack_${System.currentTimeMillis()}" }
            var id = baseId
            var suffix = 1
            while (designs.containsKey(id)) { id = "${baseId}_${suffix++}" }
            designs[id] = spec.copy(id = id, updatedAt = System.currentTimeMillis())
            added++
        }
        val next = config.copy(designs = designs)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        state.addEvent(TimelineKind.BACKUP, "已导入设计包", "$added 个设计")
        ApplyResult(true, "已导入 $added 个设计")
    }

    private fun encodeSlots(listId: String?, tapId: String?): String? {
        if (listId == null && tapId == null) return null
        return "${listId.orEmpty()}|${tapId.orEmpty()}"
    }

    private fun decodeSlots(encoded: String): Pair<String?, String?> {
        val parts = encoded.split('|', limit = 2)
        return parts.getOrNull(0)?.ifBlank { null } to parts.getOrNull(1)?.ifBlank { null }
    }

    private fun autoBackup(config: BridgeConfig) {
        runCatching {
            if (state.autoBackupEnabled) {
                state.writeBackup(BridgeStore.configToJson(config).toString(2))
            }
        }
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
        if (mode == "privacy" || mode == "demo") writeSpecialArtwork(mode, config.privacyColor)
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
     * an explicit mapping. Ensures the built-in design and its artwork exist.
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
                val hash = ArtworkKeys.artworkHash(fallback.id, fallback.updatedAt, null, fallback.accentFromCard)
                if (!bridge.existsAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
                    publishArtwork(fallback, null)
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

    /**
     * Enables the `dark_mode` rule: when the system is in night mode the hook serves the
     * built-in midnight design for every card. Ensures the theme design and artwork exist.
     */
    fun setDarkModeRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        var designs = config.designs
        if (enabled && !designs.containsKey(DARK_THEME_ID)) {
            designs = designs + (DARK_THEME_ID to DesignSpec(
                id = DARK_THEME_ID,
                name = "Midnight",
                templateId = "midnight",
                sourcePath = null,
            ))
        }
        val rules = config.rules.filterNot { it.trigger == "dark_mode" } +
            SkinRule(trigger = "dark_mode", theme = DARK_THEME_ID, enabled = enabled)
        val next = config.copy(designs = designs, rules = rules)
        if (!bridge.writeConfig(next)) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        if (enabled) {
            designs[DARK_THEME_ID]?.let { theme ->
                val hash = ArtworkKeys.artworkHash(theme.id, theme.updatedAt, null, theme.accentFromCard)
                if (!bridge.existsAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
                    publishArtwork(theme, null)
                }
            }
        }
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启深色自动换肤" else "已关闭深色自动换肤",
        )
        ApplyResult(true, if (enabled) "已开启，正在重启 Wallet" else "已关闭，正在重启 Wallet")
    }

    /**
     * Verifies that every artwork referenced by card mappings / built-in designs / global mode
     * exists on disk, and republishes the missing ones from their DesignSpec.
     */
    fun selfHeal(): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val needed = linkedMapOf<String, Pair<DesignSpec, String?>>()
        config.cards.forEach { (cardKey, card) ->
            val referenced = listOfNotNull(card.listDesignId, card.tapDesignId) + card.rotateDesignIds
            referenced.forEach { id ->
                config.designs[id]?.let { spec ->
                    val hash = ArtworkKeys.artworkHash(id, spec.updatedAt, cardKey, spec.accentFromCard)
                    needed[hash] = spec to cardKey
                }
            }
        }
        config.designs.values.filter { it.id.startsWith("builtin_") }.forEach { spec ->
            val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, null, spec.accentFromCard)
            if (!needed.containsKey(hash)) needed[hash] = spec to null
        }
        var checked = 0
        var fixed = 0
        needed.forEach { (hash, pair) ->
            checked++
            if (!bridge.existsAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
                if (publishArtwork(pair.first, pair.second)) fixed++
            }
        }
        val mode = config.globalMode
        if (mode == "privacy" || mode == "demo") {
            val path = "${RootShell.BRIDGE_DIR}/artworks/__$mode.png"
            if (!bridge.existsAbsolute(path)) {
                writeSpecialArtwork(mode, config.privacyColor)
                fixed++
            }
        }
        state.addEvent(TimelineKind.STATUS, "自愈巡检", "检查 $checked 项，修复 $fixed 项")
        ApplyResult(true, "巡检完成：检查 $checked 项，修复 $fixed 项")
    }

    /** Appends suggested sites (from the auto-hook call stack) to hookSignatures and restarts Wallet. */
    fun addHookSignatures(extra: List<HookSignatureSpec>): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val existing = config.hookSignatures
        val merged = existing + extra.filterNot { candidate ->
            existing.any { sameSignature(it, candidate) }
        }
        if (merged.size == existing.size) return ApplyResult(false, "位点已存在")
        if (!bridge.writeConfig(config.copy(hookSignatures = merged))) {
            return ApplyResult(false, "写入 Hook 位点失败，请检查 root 权限")
        }
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已采用推荐位点", "${merged.size - existing.size} 个新增")
        ApplyResult(true, "已添加 ${merged.size - existing.size} 个位点并重启 Wallet")
    }

    /** Replaces the whole bridge config (used by file-level backup import) and restarts Wallet. */
    fun importConfig(imported: BridgeConfig): ApplyResult = synchronized(lock) {
        val current = bridge.readConfig()
        val next = imported.copy(version = current.version)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        autoBackup(next)
        state.autoSkinNewCards = next.autoSkinNewCards
        state.privacyMode = next.globalMode == "privacy"
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.BACKUP,
            "已导入配置备份",
            "卡片 ${next.cards.size} · 设计 ${next.designs.size} · 位点 ${next.hookSignatures.size}",
        )
        ApplyResult(true, "已导入：卡片 ${next.cards.size} · 设计 ${next.designs.size} · 位点 ${next.hookSignatures.size}")
    }

    /**
     * Enables a schedule rule: 22:00–07:00 local time serves the built-in midnight design.
     * When [weekendOnly] is true the rule only applies on Saturday/Sunday (trigger
     * "schedule_weekend"), so both a daily and a weekend rule can coexist.
     */
    fun setScheduleRule(enabled: Boolean, weekendOnly: Boolean = false): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val trigger = if (weekendOnly) "schedule_weekend" else "schedule"
        val theme = ensureBuiltinDesign(config, DARK_THEME_ID, "Midnight", "midnight")
        val nextConfig = theme.second
        val rules = nextConfig.rules.filterNot { it.trigger == trigger } + SkinRule(
            trigger = trigger,
            theme = DARK_THEME_ID,
            enabled = enabled,
            startMinute = 22 * 60,
            endMinute = 7 * 60,
            daysMask = if (weekendOnly) WEEKEND_MASK else 127,
            windows = listOf("1320-420"),
        )
        val next = nextConfig.copy(rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        if (enabled) publishIfMissing(theme.first)
        RootShell.forceStopWallet()
        val label = if (weekendOnly) "周末定时换肤（22:00–07:00）" else "定时换肤（22:00–07:00）"
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启$label" else "已关闭$label")
        ApplyResult(true, if (enabled) "已开启$label，正在重启 Wallet" else "已关闭$label，正在重启 Wallet")
    }

    /**
     * Enables the `daily_rotate` rule: rotates through the six classic built-in designs by epoch day.
     */
    fun setDailyRotateRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        var config = bridge.readConfig()
        val themes = mutableListOf<String>()
        DesignCatalog.ids.take(6).forEach { templateId ->
            val id = "builtin_$templateId"
            val ensured = ensureBuiltinDesign(config, id, templateId.replaceFirstChar { it.uppercase() }, templateId)
            config = ensured.second
            themes += id
        }
        val rules = config.rules.filterNot { it.trigger == "daily_rotate" } + SkinRule(
            trigger = "daily_rotate",
            enabled = enabled,
            themes = themes,
        )
        val next = config.copy(rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        if (enabled) themes.forEach { id -> next.designs[id]?.let { publishIfMissing(it) } }
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启每日轮换" else "已关闭每日轮换")
        ApplyResult(true, if (enabled) "已开启每日轮换，正在重启 Wallet" else "已关闭每日轮换，正在重启 Wallet")
    }

    private fun ensureBuiltinDesign(
        config: BridgeConfig,
        id: String,
        name: String,
        templateId: String,
    ): Pair<DesignSpec, BridgeConfig> {
        config.designs[id]?.let { return it to config }
        val spec = DesignSpec(id = id, name = name, templateId = templateId, sourcePath = null)
        return spec to config.copy(designs = config.designs + (id to spec))
    }

    private fun publishIfMissing(spec: DesignSpec) {
        val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, null, spec.accentFromCard)
        if (!bridge.existsAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
            publishArtwork(spec, null)
        }
    }

    private fun sameSignature(a: HookSignatureSpec, b: HookSignatureSpec): Boolean =
        a.className == b.className &&
            a.methodName == b.methodName &&
            a.parameterTypes.joinToString(",") == b.parameterTypes.joinToString(",")

    /** Changes the privacy card fill colour and regenerates artworks/__privacy.png. */
    fun setPrivacyColor(color: Int): ApplyResult = synchronized(lock) {
        val config = bridge.readConfig()
        val next = config.copy(privacyColor = color)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        writeSpecialArtwork("privacy", color)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已更新隐私素卡颜色", "#%06X".format(color and 0xFFFFFF))
        ApplyResult(true, "隐私素卡颜色已更新并重启 Wallet")
    }

    private fun writeSpecialArtwork(mode: String, privacyColor: Int = 0) {
        val bmp = Bitmap.createBitmap(
            ArtworkComposer.DEFAULT_WIDTH, ArtworkComposer.DEFAULT_HEIGHT, Bitmap.Config.ARGB_8888,
        )
        val canvas = android.graphics.Canvas(bmp)
        val fill = if (mode == "privacy") {
            if (privacyColor != 0) privacyColor else 0xFF262A32.toInt()
        } else {
            0xFF1E3A5F.toInt()
        }
        canvas.drawColor(fill)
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

    private fun publishArtwork(spec: DesignSpec, cardKey: String?): Boolean {
        val compiled = ArtworkComposer.composeCard(spec, cardKey)
        val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, cardKey, spec.accentFromCard)
        val bytes = ByteArrayOutputStream().use { out ->
            compiled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        return bridge.writeArtworkBase64(hash, Base64.getEncoder().encodeToString(bytes))
    }

    companion object {
        const val BUILTIN_FALLBACK_ID = "builtin_violet"
        const val DARK_THEME_ID = "builtin_midnight"
        const val CHARGING_THEME_ID = "builtin_aurora"
        /** Sat + Sun bits in the Mon=bit0 … Sun=bit6 mask. */
        const val WEEKEND_MASK = 0b1100000
    }
}
