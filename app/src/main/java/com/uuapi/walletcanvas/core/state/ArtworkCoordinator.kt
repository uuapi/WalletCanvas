package com.uuapi.walletcanvas.core.state

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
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
    /** Returned when the shared config exists but cannot be read or parsed: a read-modify-write
     *  on top of the empty fallback would silently wipe designs, mappings, rules and hook sites. */
    private val configUnreadable = ApplyResult(false, "读取配置失败，未做任何修改，请检查 root 权限后重试")

    fun saveDesign(spec: DesignSpec): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val next = config.copy(designs = config.designs + (spec.id to spec))
        val ok = bridge.writeConfig(next)
        if (ok) state.addEvent(TimelineKind.STATUS, "已保存设计「${spec.name}」")
        ApplyResult(ok, if (ok) "设计已保存" else "写入共享配置失败，请检查 root 权限")
    }

    /**
     * Returns the design id for the built-in [templateId] (`builtin_<templateId>`), creating the
     * design in the shared config when it does not exist yet. Runs under the shared write lock so
     * it cannot overwrite a concurrent config update.
     */
    fun ensureBuiltinTemplate(templateId: String): String = synchronized(lock) {
        val id = "builtin_$templateId"
        // Unreadable config: skip creating the design now; a following apply() reports the failure.
        val config = bridge.readConfigOrNull() ?: return id
        if (config.designs.containsKey(id)) return id
        val spec = DesignSpec(
            id = id,
            name = templateId.replaceFirstChar { it.uppercase() },
            templateId = templateId,
            sourcePath = null,
        )
        bridge.writeConfig(config.copy(designs = config.designs + (id to spec)))
        id
    }

    /** Saves [spec] and applies it to [cardKey] in one step (used by the design editor). */
    fun saveAndApply(cardKey: String, spec: DesignSpec, slot: String = "list"): ApplyResult = synchronized(lock) {
        val saved = saveDesign(spec)
        if (!saved.ok) return saved
        apply(cardKey, spec.id, slot)
    }

    fun apply(cardKey: String, designId: String, slot: String = "list"): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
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
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入卡面配置失败")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.APPLY, "已套用设计「${spec.name}」", "卡片 $cardKey · $slot")
        ApplyResult(true, "已套用，重新打开 Wallet 后生效${backupNote(backedUp)}", nextDesign.revision)
    }

    /**
     * Applies [designId] to every card in [cardKeys] in one pass: publishes the artwork once per
     * distinct output hash, writes the config once, triggers one auto backup, restarts Wallet
     * once and records one summary event. Applying to N cards therefore no longer creates N
     * backups (which would push older backups out of the keep window) or N Wallet restarts.
     */
    fun applyBatch(cardKeys: List<String>, designId: String, slot: String = "list"): ApplyResult = synchronized(lock) {
        val keys = batchCardKeys(cardKeys)
        if (keys.isEmpty()) return ApplyResult(false, "没有可套用的卡片")
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到设计 $designId")
        val published = mutableSetOf<String>()
        for (key in keys) {
            val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, key, spec.accentFromCard)
            if (!published.add(hash)) continue
            if (!publishArtwork(spec, key)) {
                return ApplyResult(false, "写入卡面图片失败，请检查 root 权限")
            }
        }
        val next = config.copy(cards = mergeBatchCards(config.cards, keys, designId, slot))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入卡面配置失败")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.APPLY, "已批量套用设计「${spec.name}」", "${keys.size} 张卡片 · $slot")
        ApplyResult(true, "已批量套用 ${keys.size} 张，重新打开 Wallet 后生效${backupNote(backedUp)}")
    }

    /** Reverts the card to the previous slot mapping recorded in [CardDesign.history]. */
    fun rollback(cardKey: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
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
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入卡面配置失败")
        // The restored design's artwork may have been pruned after it was replaced; republish.
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.RESTORE, "已回退到上一个设计", cardKey)
        ApplyResult(true, "已回退，重新打开 Wallet 后生效${backupNote(backedUp)}")
    }

    /** Sets a free-form label on a card mapping (used for search and grouping). */
    fun setCardTag(cardKey: String, tag: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val card = config.cards[cardKey] ?: return ApplyResult(false, "该卡片尚未套用设计")
        val next = config.copy(cards = config.cards + (cardKey to card.copy(tag = tag.trim().take(16))))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入标签失败，请检查 root 权限")
        ApplyResult(true, "标签已保存")
    }

    /** Per-card privacy: hides only this card behind the privacy artwork. */
    fun setCardHidden(cardKey: String, hidden: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val card = config.cards[cardKey]
            ?: return ApplyResult(false, "请先为该卡片套用一次设计")
        val next = config.copy(cards = config.cards + (cardKey to card.copy(hidden = hidden)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        // Generates __privacy.png when it is missing/broken (and prunes it once no card is hidden).
        healLocked(next)
        state.addEvent(TimelineKind.STATUS, if (hidden) "已隐藏卡片" else "已取消隐藏卡片", cardKey)
        ApplyResult(true, if (hidden) "此卡已切换为隐私素卡" else "此卡已恢复显示")
    }

    /** Configures per-card daily rotation among the given built-in template ids (empty = off). */
    fun setCardRotation(cardKey: String, templateIds: List<String>): ApplyResult = synchronized(lock) {
        var config = bridge.readConfigOrNull() ?: return configUnreadable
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

    /**
     * Enables the `charging` rule: while charging, cards use the rule's chosen design (built-in
     * prism by default). An existing choice is kept when the rule is toggled.
     */
    fun setChargingRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val existing = config.rules.firstOrNull { it.trigger == "charging" }
        val theme = resolveRuleThemeChoice(existing, config.designs, CHARGING_THEME_ID)
        val designs = ensureRuleDefaultDesign(config, theme, CHARGING_THEME_ID, "Prism", "prism")
        val rules = upsertRule(config.rules, SkinRule(trigger = "charging", theme = theme, enabled = enabled))
        val next = config.copy(designs = designs, rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启充电中换肤" else "已关闭充电中换肤")
        val message = if (enabled) "已开启充电中换肤，重新打开 Wallet 后生效" else "已关闭充电中换肤，重新打开 Wallet 后生效"
        ApplyResult(true, message + backupNote(backedUp))
    }

    /**
     * Enables the `low_battery` rule: below 20% battery, cards use the rule's chosen design
     * (built-in carbon by default). An existing choice is kept when the rule is toggled.
     */
    fun setLowBatteryRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val existing = config.rules.firstOrNull { it.trigger == "low_battery" }
        val theme = resolveRuleThemeChoice(existing, config.designs, DARK_THEME_ID)
        val designs = ensureRuleDefaultDesign(config, theme, DARK_THEME_ID, "Carbon", "carbon")
        val rules = upsertRule(config.rules, SkinRule(trigger = "low_battery", theme = theme, enabled = enabled))
        val next = config.copy(designs = designs, rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启低电量换肤" else "已关闭低电量换肤")
        val message = if (enabled) "已开启低电量换肤，重新打开 Wallet 后生效" else "已关闭低电量换肤，重新打开 Wallet 后生效"
        ApplyResult(true, message + backupNote(backedUp))
    }

    /** Renames a saved design. */
    fun renameDesign(designId: String, newName: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到设计")
        val trimmed = newName.trim().take(24)
        if (trimmed.isEmpty()) return ApplyResult(false, "名称不能为空")
        val next = config.copy(designs = config.designs + (designId to spec.copy(name = trimmed)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        ApplyResult(true, "已重命名为「$trimmed」")
    }

    /**
     * Deletes a design and strips it from every card mapping, rule, rotation list and history
     * entry. Deleting the auto-skin fallback also turns auto-skinning off so it cannot dangle.
     */
    fun deleteDesign(designId: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        if (!config.designs.containsKey(designId)) return ApplyResult(false, "找不到设计")
        val updatedCards = stripDesignFromCards(config.cards, designId)
        // Rules that only pointed at the deleted design would silently do nothing while their
        // switches still looked enabled; drop them (or trim them) together with the design.
        val updatedRules = stripDesignFromRules(config.rules, designId)
        val removedRules = config.rules.size - updatedRules.size
        val fallbackDisabled = designId == BUILTIN_FALLBACK_ID && config.autoSkinNewCards
        val next = config.copy(
            designs = config.designs - designId,
            cards = updatedCards,
            rules = updatedRules,
            autoSkinNewCards = if (fallbackDisabled) false else config.autoSkinNewCards,
        )
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        if (fallbackDisabled) state.autoSkinNewCards = false
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已删除设计", designId)
        val extras = buildString {
            if (removedRules > 0) append("，并停用 $removedRules 条相关规则")
            if (fallbackDisabled) append("，已同时关闭新卡自动换肤")
        }
        ApplyResult(true, "已删除设计并解除对应卡面的套用$extras${backupNote(backedUp)}")
    }

    /** Serialises selected (or all) designs as a portable design pack; empty when config is unreadable. */
    fun exportDesignPack(designIds: List<String>? = null): String {
        val config = bridge.readConfigOrNull() ?: return ""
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
        val config = bridge.readConfigOrNull() ?: return configUnreadable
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

    /** Returns false only when auto backup is enabled and the snapshot could not be written. */
    private fun autoBackup(config: BridgeConfig): Boolean {
        if (!state.autoBackupEnabled) return true
        val ok = runCatching {
            state.writeBackup(BridgeStore.configToJson(config).toString(2))
        }.getOrDefault(false)
        if (!ok) state.addEvent(TimelineKind.STATUS, "自动备份失败", "配置已保存，但未能写入下载目录备份")
        return ok
    }

    private fun backupNote(backedUp: Boolean): String =
        if (backedUp) "" else "；但自动备份失败，请检查存储空间"

    fun restore(cardKey: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val next = config.copy(cards = config.cards - cardKey)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入卡面配置失败")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.RESTORE, "已还原卡片原图", cardKey)
        ApplyResult(true, "已还原原图${backupNote(backedUp)}")
    }

    /**
     * Restores every card to Google Wallet's original art: clears all card mappings, schedule /
     * condition rules and the global mode, turns off auto-skinning new cards, and restarts Wallet.
     * Saved designs are kept so they can be re-applied later.
     */
    fun restoreAll(): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val next = config.copy(
            cards = emptyMap(),
            rules = emptyList(),
            globalMode = "normal",
            autoSkinNewCards = false,
        )
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        state.privacyMode = false
        state.autoSkinNewCards = false
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.RESTORE, "已还原全部原图")
        ApplyResult(true, "已还原全部原图${backupNote(backedUp)}")
    }

    fun setGlobalMode(mode: String): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val next = config.copy(globalMode = mode)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入失败")
        // Publishes the special artwork for privacy/demo and prunes the one no longer used.
        healLocked(next)
        state.privacyMode = mode == "privacy"
        RootShell.forceStopWallet()
        val label = when (mode) {
            "privacy" -> "隐私素卡模式"
            "demo" -> "演示模式"
            else -> "普通模式"
        }
        state.addEvent(TimelineKind.STATUS, "全局模式切换为「$label」")
        ApplyResult(true, "已切换为「$label」，重新打开 Wallet 后生效")
    }

    /** Toggles the experimental Glide/Coil auto-detection hook; takes effect after Wallet restarts. */
    fun setAutoImageLoaderHook(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        if (!bridge.writeConfig(config.copy(autoImageLoaderHook = enabled))) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启自动适配卡面入口" else "已关闭自动适配卡面入口",
        )
        ApplyResult(true, if (enabled) "已开启，重新打开 Wallet 后生效" else "已关闭，重新打开 Wallet 后生效")
    }

    /**
     * Enables the hook-side fallback that applies the built-in gradient design to any card without
     * an explicit mapping. Ensures the built-in design and its artwork exist.
     */
    fun setAutoSkinNewCards(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        // The hook's fallback resolves exactly BUILTIN_FALLBACK_ID, so make sure that design (not
        // just any `builtin_*` design) exists before enabling.
        val ensured = ensureBuiltinDesign(config, BUILTIN_FALLBACK_ID, "Violet", "gradient")
        val next = ensured.second.copy(autoSkinNewCards = enabled)
        if (!bridge.writeConfig(next)) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        if (enabled) publishIfMissing(ensured.first)
        state.autoSkinNewCards = enabled
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启新卡自动换肤" else "已关闭新卡自动换肤",
        )
        ApplyResult(true, if (enabled) "已开启，重新打开 Wallet 后生效" else "已关闭，重新打开 Wallet 后生效")
    }

    /**
     * Enables the `dark_mode` rule: when the system is in night mode the hook serves the rule's
     * chosen design (built-in carbon by default) for every card. Ensures the default design and
     * the rule's artwork exist.
     */
    fun setDarkModeRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val existing = config.rules.firstOrNull { it.trigger == "dark_mode" }
        val theme = resolveRuleThemeChoice(existing, config.designs, DARK_THEME_ID)
        val designs = ensureRuleDefaultDesign(config, theme, DARK_THEME_ID, "Carbon", "carbon")
        val rules = upsertRule(config.rules, SkinRule(trigger = "dark_mode", theme = theme, enabled = enabled))
        val next = config.copy(designs = designs, rules = rules)
        if (!bridge.writeConfig(next)) {
            return ApplyResult(false, "写入配置失败，请检查 root 权限")
        }
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(
            TimelineKind.STATUS,
            if (enabled) "已开启深色自动换肤" else "已关闭深色自动换肤",
        )
        val message = if (enabled) "已开启，重新打开 Wallet 后生效" else "已关闭，重新打开 Wallet 后生效"
        ApplyResult(true, message + backupNote(backedUp))
    }

    /**
     * Points a single-theme scenario rule (dark_mode / schedule / schedule_weekend / charging /
     * low_battery) at any saved design, built-in or custom.
     */
    fun setRuleTheme(trigger: String, designId: String): ApplyResult = synchronized(lock) {
        if (trigger == "daily_rotate") return ApplyResult(false, "每日轮换在多个内置设计之间轮换，不能只换成单个设计")
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val rule = config.rules.firstOrNull { it.trigger == trigger }
            ?: return ApplyResult(false, "请先开启${ruleLabel(trigger)}")
        val spec = config.designs[designId] ?: return ApplyResult(false, "找不到这个设计")
        val name = spec.name.ifBlank { spec.id }
        if (rule.theme == designId) return ApplyResult(true, "${ruleLabel(trigger)}已经在使用「$name」")
        val next = config.copy(rules = upsertRule(config.rules, rule.copy(theme = designId)))
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已更换${ruleLabel(trigger)}的设计", "「$name」")
        ApplyResult(true, "已将${ruleLabel(trigger)}换成「$name」，重新打开 Wallet 后生效${backupNote(backedUp)}")
    }

    /**
     * Moves a scenario rule one step up or down in priority: when several rules match, the rule
     * stored earlier in the config wins.
     */
    fun moveRulePriority(trigger: String, up: Boolean): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val nextRules = shiftRule(config.rules, trigger, if (up) -1 else 1)
        if (nextRules == config.rules) {
            return ApplyResult(false, "已经在最${if (up) "前" else "后"}面了")
        }
        val next = config.copy(rules = nextRules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已调整规则优先级", "${ruleLabel(trigger)}${if (up) "上移" else "下移"}")
        ApplyResult(true, "已调整规则优先级，重新打开 Wallet 后生效${backupNote(backedUp)}")
    }

    /**
     * Verifies that every artwork referenced by card mappings / built-in designs / global mode
     * exists on disk, and republishes the missing ones from their DesignSpec.
     */
    fun selfHeal(): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val (checked, fixed) = healLocked(config)
        state.addEvent(TimelineKind.STATUS, "自愈巡检", "检查 $checked 项，修复 $fixed 项")
        ApplyResult(true, "巡检完成：检查 $checked 项，修复 $fixed 项")
    }

    /**
     * Makes sure every artwork [config] references exists on disk as a valid PNG, republishing
     * missing or broken ones from their DesignSpec: card mappings (hashed with the card key), rule
     * themes (hashed like built-in designs, i.e. without a card key), built-in designs, and the
     * privacy/demo special artwork. PNG files under artworks/ that nothing references are deleted.
     * Caller must hold [lock]. Returns how many artworks were checked and how many were rewritten
     * or pruned.
     */
    private fun healLocked(config: BridgeConfig): Pair<Int, Int> {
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
        config.rules.forEach { rule ->
            (listOf(rule.theme) + rule.themes).filter { it.isNotBlank() }.forEach { id ->
                config.designs[id]?.let { spec ->
                    val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, null, spec.accentFromCard)
                    if (!needed.containsKey(hash)) needed[hash] = spec to null
                }
            }
        }
        config.designs.values.filter { it.id.startsWith("builtin_") }.forEach { spec ->
            val hash = ArtworkKeys.artworkHash(spec.id, spec.updatedAt, null, spec.accentFromCard)
            if (!needed.containsKey(hash)) needed[hash] = spec to null
        }
        val dir = "${RootShell.BRIDGE_DIR}/artworks"
        var checked = 0
        var fixed = 0
        needed.forEach { (hash, pair) ->
            checked++
            // Validate the PNG signature, not just existence: a truncated file left behind by an
            // interrupted write used to be trusted forever and show up as a broken card.
            if (!bridge.isValidPngAbsolute("$dir/$hash.png")) {
                if (publishArtwork(pair.first, pair.second)) fixed++
            }
        }
        // __privacy.png is used both by the global privacy mode and by individual hidden cards;
        // __demo.png only by the demo mode.
        val needPrivacy = config.globalMode == "privacy" || config.cards.values.any { it.hidden }
        val needDemo = config.globalMode == "demo"
        if (needPrivacy) {
            checked++
            if (!bridge.isValidPngAbsolute("$dir/__privacy.png")) {
                if (writeSpecialArtwork("privacy", config.privacyColor)) fixed++
            }
        }
        if (needDemo) {
            checked++
            if (!bridge.isValidPngAbsolute("$dir/__demo.png")) {
                if (writeSpecialArtwork("demo", config.privacyColor)) fixed++
            }
        }
        // Prune artwork files nothing references any more, so designs/artworks do not grow without
        // bound when cards are re-skinned, restored or designs deleted. Temp files from atomic
        // writes do not end in ".png" and are left alone.
        val keep = needed.keys.mapTo(mutableSetOf()) { "$it.png" }
        if (needPrivacy) keep += "__privacy.png"
        if (needDemo) keep += "__demo.png"
        bridge.listAbsolute(dir)
            .filter { it.endsWith(".png") && it !in keep }
            .forEach { name -> if (bridge.deleteAbsolute("$dir/$name")) fixed++ }
        return checked to fixed
    }

    /**
     * Parses backup text and imports it through [importConfig]. Invalid content leaves every
     * setting untouched and reports why, so the backup sheet can show the failure safely.
     */
    fun importConfigText(raw: String): ApplyResult {
        val parsed = bridge.parseConfig(raw)
            ?: return ApplyResult(false, "这份备份的内容无法识别，未做任何修改")
        return importConfig(parsed)
    }

    /** Replaces the whole bridge config (used by file-level backup import) and restarts Wallet. */
    fun importConfig(imported: BridgeConfig): ApplyResult = synchronized(lock) {
        val current = bridge.readConfigOrNull() ?: return configUnreadable
        val next = imported.copy(version = current.version)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        // Artwork files are not part of the backup: republish whatever the imported config needs,
        // otherwise mappings/rules silently fall back to the original card art.
        val (_, repaired) = healLocked(next)
        val backedUp = autoBackup(next)
        state.autoSkinNewCards = next.autoSkinNewCards
        state.privacyMode = next.globalMode == "privacy"
        RootShell.forceStopWallet()
        val repairedText = if (repaired > 0) "，已补全 $repaired 张卡面图" else ""
        state.addEvent(
            TimelineKind.BACKUP,
            "已导入配置备份",
            "卡片 ${next.cards.size} · 设计 ${next.designs.size}$repairedText",
        )
        ApplyResult(true, "已导入：卡片 ${next.cards.size} · 设计 ${next.designs.size}$repairedText${backupNote(backedUp)}")
    }

    /**
     * Enables a schedule rule: 22:00–07:00 local time serves the rule's chosen design (built-in
     * carbon by default). When [weekendOnly] is true the rule only applies on Saturday/Sunday
     * (trigger "schedule_weekend"), so both a daily and a weekend rule can coexist.
     */
    fun setScheduleRule(enabled: Boolean, weekendOnly: Boolean = false): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val trigger = if (weekendOnly) "schedule_weekend" else "schedule"
        val existing = config.rules.firstOrNull { it.trigger == trigger }
        val theme = resolveRuleThemeChoice(existing, config.designs, DARK_THEME_ID)
        val designs = ensureRuleDefaultDesign(config, theme, DARK_THEME_ID, "Carbon", "carbon")
        val rules = upsertRule(
            config.rules,
            SkinRule(
                trigger = trigger,
                theme = theme,
                enabled = enabled,
                startMinute = 22 * 60,
                endMinute = 7 * 60,
                daysMask = if (weekendOnly) WEEKEND_MASK else 127,
                windows = listOf("1320-420"),
            ),
        )
        val next = config.copy(designs = designs, rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        val label = if (weekendOnly) "周末定时换肤（22:00–07:00）" else "定时换肤（22:00–07:00）"
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启$label" else "已关闭$label")
        val message = if (enabled) "已开启$label，重新打开 Wallet 后生效" else "已关闭$label，重新打开 Wallet 后生效"
        ApplyResult(true, message + backupNote(backedUp))
    }

    /**
     * Enables the `daily_rotate` rule: rotates through the six classic built-in designs by epoch day.
     */
    fun setDailyRotateRule(enabled: Boolean): ApplyResult = synchronized(lock) {
        var config = bridge.readConfigOrNull() ?: return configUnreadable
        val themes = mutableListOf<String>()
        DesignCatalog.ids.forEach { templateId ->
            val id = "builtin_$templateId"
            val ensured = ensureBuiltinDesign(config, id, templateId.replaceFirstChar { it.uppercase() }, templateId)
            config = ensured.second
            themes += id
        }
        val rules = upsertRule(
            config.rules,
            SkinRule(
                trigger = "daily_rotate",
                theme = "",
                enabled = enabled,
                themes = themes,
            ),
        )
        val next = config.copy(rules = rules)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        healLocked(next)
        val backedUp = autoBackup(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, if (enabled) "已开启每日轮换" else "已关闭每日轮换")
        val message = if (enabled) "已开启每日轮换，重新打开 Wallet 后生效" else "已关闭每日轮换，重新打开 Wallet 后生效"
        ApplyResult(true, message + backupNote(backedUp))
    }

    /**
     * When a rule falls back to its default built-in [defaultId], adds that design to the config
     * if it is missing. A rule that already points at a saved (built-in or custom) design keeps its
     * choice untouched.
     */
    private fun ensureRuleDefaultDesign(
        config: BridgeConfig,
        chosenTheme: String,
        defaultId: String,
        defaultName: String,
        defaultTemplate: String,
    ): Map<String, DesignSpec> {
        if (chosenTheme != defaultId || config.designs.containsKey(defaultId)) return config.designs
        return config.designs + (defaultId to DesignSpec(
            id = defaultId,
            name = defaultName,
            templateId = defaultTemplate,
            sourcePath = null,
        ))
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
        if (!bridge.isValidPngAbsolute("${RootShell.BRIDGE_DIR}/artworks/$hash.png")) {
            publishArtwork(spec, null)
        }
    }

    /** Changes the privacy card fill colour and regenerates artworks/__privacy.png. */
    fun setPrivacyColor(color: Int): ApplyResult = synchronized(lock) {
        val config = bridge.readConfigOrNull() ?: return configUnreadable
        val next = config.copy(privacyColor = color)
        if (!bridge.writeConfig(next)) return ApplyResult(false, "写入配置失败，请检查 root 权限")
        writeSpecialArtwork("privacy", color)
        healLocked(next)
        RootShell.forceStopWallet()
        state.addEvent(TimelineKind.STATUS, "已更新隐私素卡颜色", "#%06X".format(color and 0xFFFFFF))
        ApplyResult(true, "隐私素卡颜色已更新，重新打开 Wallet 后生效")
    }

    private fun writeSpecialArtwork(mode: String, privacyColor: Int = 0): Boolean {
        val bmp = createBitmap(ArtworkComposer.DEFAULT_WIDTH, ArtworkComposer.DEFAULT_HEIGHT)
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
        return bridge.writeArtworkRaw("__$mode.png", Base64.getEncoder().encodeToString(bytes))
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
        /** Process-wide write lock: every coordinator instance edits the same shared config.json. */
        private val lock = Any()
        const val BUILTIN_FALLBACK_ID = "builtin_gradient"
        const val DARK_THEME_ID = "builtin_carbon"
        const val CHARGING_THEME_ID = "builtin_prism"
        /** Sat + Sun bits in the Mon=bit0 … Sun=bit6 mask. */
        const val WEEKEND_MASK = 0b1100000
    }
}
