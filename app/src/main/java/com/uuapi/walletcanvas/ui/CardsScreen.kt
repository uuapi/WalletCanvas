package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardKind
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CardsSnapshot(val seen: List<SeenEntry>, val config: BridgeConfig)

private fun loadCardsSnapshot(bridge: BridgeStore): CardsSnapshot =
    CardsSnapshot(bridge.readSeen().dedupByKey(), bridge.readConfig())

fun LazyListScope.CardsScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    revision: Int,
    onRefresh: () -> Unit,
    toast: ToastHostState,
) {
    item(key = "cards") {
        val snapshot by rememberLoaded(revision) { loadCardsSnapshot(bridge) }
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var selectedCard by remember { mutableStateOf<SeenEntry?>(null) }
        var editorCard by remember { mutableStateOf<SeenEntry?>(null) }
        var editorPhoto by remember { mutableStateOf<String?>(null) }
        var libraryCard by remember { mutableStateOf<SeenEntry?>(null) }
        var slot by remember { mutableStateOf("list") }
        var query by remember { mutableStateOf("") }
        var filter by remember { mutableStateOf("all") }
        var selectedTag by remember { mutableStateOf<String?>(null) }
        var showBatch by remember { mutableStateOf(false) }
        var batchSlot by remember { mutableStateOf("list") }
        var tagDraft by remember { mutableStateOf("") }
        var rotateDraft by remember { mutableStateOf(listOf<String>()) }

        LaunchedEffect(selectedCard) {
            val entry = selectedCard
            tagDraft = entry?.let { snapshot?.config?.cards?.get(it.sha256)?.tag.orEmpty() }.orEmpty()
            rotateDraft = entry?.let { e ->
                snapshot?.config?.cards?.get(e.sha256)?.rotateDesignIds
                    ?.map { it.removePrefix("builtin_") }.orEmpty()
            }.orEmpty()
        }

        // Composition, PNG compression and `su` writes all run on the IO dispatcher.
        fun runAction(block: () -> ApplyResult) {
            if (busy) return
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching(block).getOrElse { ApplyResult(false, it.message ?: "操作失败") }
                }
                busy = false
                if (result.ok) toast.success(result.message) else toast.error(result.message)
                onRefresh()
            }
        }

        Spacer(Modifier.height(16.dp))
        val snap = snapshot
        TopBarTitle("卡片", "从 Google Wallet 识别到 ${snap?.seen?.size ?: 0} 张卡面")
        Spacer(Modifier.height(8.dp))
        SettingsActionRow(
            icon = R.drawable.ic_wc_refresh,
            title = "重新扫描",
            summary = "重新读取卡面 URL 与映射状态",
            onClick = onRefresh,
        )
        Spacer(Modifier.height(12.dp))

        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_wc_cards,
                title = "批量套用内置设计",
                summary = "选择模板与槽位后应用到全部已识别卡片",
                onClick = { showBatch = true },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_wc_lock,
                title = "一键隐私素卡",
                summary = "全局切换无徽标、无卡名的统一素卡，再点恢复",
                onClick = {
                    val next = if (snap?.config?.globalMode == "privacy") "normal" else "privacy"
                    runAction { coordinator.setGlobalMode(next) }
                },
            )
        }
        Spacer(Modifier.height(16.dp))

        SectionHeader("已识别卡片")
        if (snap == null) {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    ApkUiKitText("正在读取卡面列表…", role = ApkUiTextRole.Note)
                }
            }
        } else if (snap.seen.isEmpty()) {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    ApkUiKitText("还没有识别到卡片", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(4.dp))
                    ApkUiKitText("请先打开一次 Google Wallet 浏览卡片，或检查 Hook 状态与位点配置", role = ApkUiTextRole.Note)
                }
            }
        } else {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("搜索 URL / 摘要 / 上下文") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("all" to "全部", "mapped" to "已换肤", "raw" to "原图").forEach { (value, label) ->
                    if (filter == value) {
                        Button(onClick = { filter = value }, modifier = Modifier.weight(1f)) { Text(label) }
                    } else {
                        OutlinedButton(onClick = { filter = value }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val allTags = snap.seen
                .mapNotNull { e -> snap.config.cards[e.sha256]?.tag?.takeIf { it.isNotBlank() } }
                .distinct()
            if (allTags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    (listOf<String?>(null) + allTags).forEach { tag ->
                        if (selectedTag == tag) {
                            Button(onClick = { selectedTag = tag }) { Text(tag ?: "全部标签") }
                        } else {
                            OutlinedButton(onClick = { selectedTag = tag }) { Text(tag ?: "全部标签") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val visible = snap.seen.filter { entry ->
                val card = snap.config.cards[entry.sha256]
                val mapped = card?.enabled == true && (card.listDesignId != null || card.tapDesignId != null)
                val matchesFilter = when (filter) {
                    "mapped" -> mapped
                    "raw" -> !mapped
                    else -> true
                }
                val matchesTag = selectedTag == null || card?.tag == selectedTag
                val q = query.trim().lowercase()
                val matchesQuery = q.isEmpty() ||
                    entry.label.lowercase().contains(q) ||
                    entry.sha256.contains(q) ||
                    entry.context.lowercase().contains(q) ||
                    entry.url.lowercase().contains(q) ||
                    card?.tag?.lowercase()?.contains(q) == true
                matchesFilter && matchesTag && matchesQuery
            }
            if (visible.isEmpty()) {
                GroupCard {
                    GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                        ApkUiKitText("没有符合筛选条件的卡片", role = ApkUiTextRole.Note)
                    }
                }
            }
            visible.forEach { entry ->
                val card = snap.config.cards[entry.sha256]
                val mapped = card?.enabled == true && (card.listDesignId != null || card.tapDesignId != null)
                GroupCard {
                    GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            ApkUiKitText(
                                entry.label,
                                role = ApkUiTextRole.ActionLabel,
                                modifier = Modifier.weight(1f),
                            )
                            StatusTag(
                                text = if (mapped) "已换肤" else "原图",
                                level = if (mapped) StatusLevel.OK else StatusLevel.INFO,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val slots = buildString {
                            val kindLabel = when (ArtworkKeys.kindOf(entry.url)) {
                                CardKind.TRANSIT -> "公交"
                                CardKind.PASS -> "票券"
                                CardKind.PAYMENT -> "支付"
                                CardKind.UNKNOWN -> "未知"
                            }
                            append("[$kindLabel] ")
                            if (!card?.tag.isNullOrBlank()) append("#${card?.tag}  ")
                            if (card?.hidden == true) append("已隐藏  ")
                            if (!card?.rotateDesignIds.isNullOrEmpty()) append("轮换×${card?.rotateDesignIds?.size}  ")
                            card?.listDesignId?.let { append("列表 ").append(it.removePrefix("builtin_")).append("  ") }
                            card?.tapDesignId?.let { append("刷卡 ").append(it.removePrefix("builtin_")).append("  ") }
                        }.trim()
                        ApkUiKitText(
                            "${entry.sha256.take(12)}… · ${entry.context}" + if (slots.isNotBlank()) " · $slots" else "",
                            role = ApkUiTextRole.Note,
                        )
                    }
                    RowDivider()
                    GroupBlock(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StyleButton(
                                text = "选择卡面",
                                onClick = { selectedCard = entry },
                                modifier = Modifier.weight(1f),
                            )
                            if (!card?.history.isNullOrEmpty()) {
                                OutlinedButton(
                                    onClick = { runAction { coordinator.rollback(entry.sha256) } },
                                    modifier = Modifier.weight(1f),
                                ) { Text("回退") }
                            }
                            if (card?.enabled == true) {
                                OutlinedButton(
                                    onClick = { runAction { coordinator.restore(entry.sha256) } },
                                    modifier = Modifier.weight(1f),
                                ) { Text("还原") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(86.dp))

        selectedCard?.let { card ->
            StyleBottomSheet(title = "为 ${card.label} 选择卡面", onDismissRequest = { selectedCard = null }) {
                ApkUiKitText("应用到哪个槽位", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("list" to "列表", "tap" to "刷卡", "both" to "两者").forEach { (value, label) ->
                        val selected = slot == value
                        if (selected) {
                            Button(onClick = { slot = value }, modifier = Modifier.weight(1f)) { Text(label) }
                        } else {
                            OutlinedButton(onClick = { slot = value }, modifier = Modifier.weight(1f)) { Text(label) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val kind = ArtworkKeys.kindOf(card.url)
                val recommended = when (kind) {
                    CardKind.TRANSIT -> "mesh"
                    CardKind.PASS -> "prism"
                    else -> "gradient"
                }
                val kindText = when (kind) {
                    CardKind.TRANSIT -> "公交卡"
                    CardKind.PASS -> "票券"
                    CardKind.PAYMENT -> "支付卡"
                    CardKind.UNKNOWN -> "未知类型"
                }
                OutlinedButton(
                    onClick = {
                        selectedCard = null
                        runAction {
                            val designId = ensureTemplateDesign(bridge, recommended)
                            coordinator.apply(card.sha256, designId, slot = slot)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("推荐模板：${DesignCatalog.label(recommended)}（$kindText）") }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText("单卡隐藏", role = ApkUiTextRole.ActionLabel)
                        ApkUiKitText("仅这张卡显示隐私素卡，其他卡不受影响", role = ApkUiTextRole.Note)
                    }
                    Switch(
                        checked = card.let { snapshot?.config?.cards?.get(it.sha256)?.hidden } == true,
                        onCheckedChange = { hidden ->
                            runAction { coordinator.setCardHidden(card.sha256, hidden) }
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                ApkUiKitText("内置设计", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                DesignCatalog.ids.chunked(3).forEach { rowIds ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        rowIds.forEach { templateId ->
                            OutlinedButton(
                                onClick = {
                                    selectedCard = null
                                    runAction {
                                        val designId = ensureTemplateDesign(bridge, templateId)
                                        coordinator.apply(card.sha256, designId, slot = slot)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(DesignCatalog.label(templateId), maxLines = 1) }
                        }
                        repeat(3 - rowIds.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        selectedCard = null
                        editorPhoto = null
                        editorCard = card
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("自定义设计（照片 / 参数 / 图层 / 打码）") }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        selectedCard = null
                        libraryCard = card
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("从素材库选图（Cardentify / CardArt）") }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = tagDraft,
                    onValueChange = { tagDraft = it.take(16) },
                    label = { Text("卡片标签（如 主力 / 公交，用于搜索）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { runAction { coordinator.setCardTag(card.sha256, tagDraft) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("保存标签") }
                Spacer(Modifier.height(10.dp))
                ApkUiKitText("多设计轮换（每日按日期切换，已选 ${rotateDraft.size}）", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                DesignCatalog.ids.chunked(3).forEach { rowIds ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        rowIds.forEach { templateId ->
                            val chosen = templateId in rotateDraft
                            if (chosen) {
                                Button(
                                    onClick = { rotateDraft = rotateDraft - templateId },
                                    modifier = Modifier.weight(1f),
                                ) { Text(DesignCatalog.label(templateId), maxLines = 1) }
                            } else {
                                OutlinedButton(
                                    onClick = { rotateDraft = rotateDraft + templateId },
                                    modifier = Modifier.weight(1f),
                                ) { Text(DesignCatalog.label(templateId), maxLines = 1) }
                            }
                        }
                        repeat(3 - rowIds.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedButton(
                    onClick = { runAction { coordinator.setCardRotation(card.sha256, rotateDraft) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (rotateDraft.isEmpty()) "关闭轮换" else "保存轮换（${rotateDraft.size} 个设计）") }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (showBatch) {
            StyleBottomSheet(title = "批量套用内置设计", onDismissRequest = { showBatch = false }) {
                ApkUiKitText("应用到哪个槽位", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("list" to "列表", "tap" to "刷卡", "both" to "两者").forEach { (value, label) ->
                        if (batchSlot == value) {
                            Button(onClick = { batchSlot = value }, modifier = Modifier.weight(1f)) { Text(label) }
                        } else {
                            OutlinedButton(onClick = { batchSlot = value }, modifier = Modifier.weight(1f)) { Text(label) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                ApkUiKitText("选择模板（将应用到 ${snap?.seen?.size ?: 0} 张卡片）", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                DesignCatalog.ids.chunked(3).forEach { rowIds ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        rowIds.forEach { templateId ->
                            OutlinedButton(
                                onClick = {
                                    val entries = snap?.seen.orEmpty()
                                    val chosenSlot = batchSlot
                                    showBatch = false
                                    runAction {
                                        var ok = 0
                                        entries.forEach { entry ->
                                            val designId = ensureTemplateDesign(bridge, templateId)
                                            if (coordinator.apply(entry.sha256, designId, slot = chosenSlot).ok) ok++
                                        }
                                        ApplyResult(ok > 0, if (ok > 0) "已批量套用 ${DesignCatalog.label(templateId)} · $ok 张" else "没有可套用的卡片")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(DesignCatalog.label(templateId), maxLines = 1) }
                        }
                        repeat(3 - rowIds.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        libraryCard?.let { card ->
            LibraryScreen(
                toast = toast,
                onDismiss = { libraryCard = null },
                onPicked = { path ->
                    libraryCard = null
                    editorPhoto = path
                    editorCard = card
                },
            )
        }

        editorCard?.let { card ->
            DesignEditorScreen(
                cardKey = card.sha256,
                cardLabel = card.label,
                artUrl = card.url,
                slot = slot,
                coordinator = coordinator,
                stateStore = stateStore,
                toast = toast,
                onDismiss = { editorCard = null; editorPhoto = null },
                onRefresh = onRefresh,
                initialPhotoPath = editorPhoto,
            )
        }
    }
}

private fun ensureTemplateDesign(bridge: BridgeStore, templateId: String): String {
    val id = "builtin_$templateId"
    val config = bridge.readConfig()
    if (config.designs.containsKey(id)) return id
    val spec = DesignSpec(
        id = id,
        name = templateId.replaceFirstChar { it.uppercase() },
        templateId = templateId,
        sourcePath = null,
    )
    bridge.writeConfig(config.copy(designs = config.designs + (id to spec)))
    return id
}

private fun List<SeenEntry>.dedupByKey(): List<SeenEntry> =
    distinctBy { it.sha256 }.sortedByDescending { it.seenAt }
