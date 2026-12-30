package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Column as FColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SegmentedTabs
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleChip
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.StyleSearchField
import com.uuapi.apkuikit.StyleSwitch
import com.uuapi.apkuikit.StyleTextField
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.CardKind
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CardsSnapshot(
    val seen: List<SeenEntry>,
    val config: BridgeConfig,
    val seenHealthy: Boolean = true,
)

/**
 * Returns the key a card's mapping is actually stored under: the canonical hash when present,
 * otherwise the raw URL hash written by older builds. Passing this key to every action keeps
 * legacy mappings visible and editable instead of silently creating a second canonical entry.
 */
internal fun resolveCardMappingKey(config: BridgeConfig, entry: SeenEntry): String {
    if (config.cards.containsKey(entry.sha256)) return entry.sha256
    val rawKey = ArtworkKeys.sha256(entry.url)
    return if (config.cards.containsKey(rawKey)) rawKey else entry.sha256
}

internal fun CardsSnapshot.mappingKeyFor(entry: SeenEntry): String =
    resolveCardMappingKey(config, entry)

/** Null when the config file exists but could not be read or parsed: the caller keeps its old
 *  data instead of showing an empty library. */
private fun loadCardsSnapshot(bridge: BridgeStore): CardsSnapshot? {
    val snapshot = bridge.readUiSnapshot(includeSeen = true)
    if (!snapshot.configHealthy) return null
    return CardsSnapshot(snapshot.seen.orEmpty().dedupByKey(), snapshot.config, snapshot.seenHealthy)
}

/**
 * State for the cards tab, held above the lazy list so each recognised card can be its own lazy
 * item (the list no longer composes every row up front) while the search / filter / slot drafts
 * and the detail sheets survive scrolling and item recycling.
 */
internal class CardsUi internal constructor(
    val coordinator: ArtworkCoordinator,
    val stateStore: StateStore,
    val toast: ToastHostState,
    private val onRefresh: () -> Unit,
    private val scope: CoroutineScope,
) {
    var snapshot by mutableStateOf<CardsSnapshot?>(null)
    var loadFailed by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var selectedCard by mutableStateOf<SeenEntry?>(null)
    var editorCard by mutableStateOf<SeenEntry?>(null)
    var editorPhoto by mutableStateOf<String?>(null)
    var libraryCard by mutableStateOf<SeenEntry?>(null)
    var slot by mutableStateOf("list")
    var query by mutableStateOf("")
    var filter by mutableStateOf("all")
    var selectedTag by mutableStateOf<String?>(null)
    var kindFilter by mutableStateOf<CardKind?>(null)
    var showBatch by mutableStateOf(false)
    var batchSlot by mutableStateOf("list")
    var tagDraft by mutableStateOf("")
    var rotateDraft by mutableStateOf(listOf<String>())

    // Composition, PNG compression and 'su' writes all run on the IO dispatcher.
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

    fun refresh() = onRefresh()

    /** Opens the card sheet and seeds its drafts from the latest snapshot. */
    fun selectCard(entry: SeenEntry) {
        selectedCard = entry
        val snap = snapshot
        val card = snap?.config?.cards?.get(snap.mappingKeyFor(entry))
        tagDraft = card?.tag.orEmpty()
        rotateDraft = card?.rotateDesignIds?.map { it.removePrefix("builtin_") }.orEmpty()
    }
}

/**
 * Creates the cards-tab state holder and reloads its snapshot on the IO dispatcher whenever
 * [revision] changes while the tab is [active] (or when the tab is entered).
 */
@Composable
internal fun rememberCardsUi(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    revision: Int,
    active: Boolean,
    toast: ToastHostState,
    onRefresh: () -> Unit,
): CardsUi {
    val scope = rememberCoroutineScope()
    val ui = remember(bridge, coordinator, stateStore, toast) {
        CardsUi(coordinator, stateStore, toast, onRefresh, scope)
    }
    LaunchedEffect(active, revision) {
        if (active) {
            val loaded = withContext(Dispatchers.IO) { loadCardsSnapshot(bridge) }
            if (loaded != null) {
                ui.snapshot = loaded
                ui.loadFailed = false
            } else {
                // Keep the previous list if there is one; only surface the failure on a cold load.
                ui.loadFailed = true
            }
        }
    }
    return ui
}

private fun filterCards(
    snap: CardsSnapshot,
    query: String,
    filter: String,
    selectedTag: String?,
    kindFilter: CardKind? = null,
): List<SeenEntry> {
    val q = query.trim().lowercase()
    return snap.seen.filter { entry ->
        val card = snap.config.cards[snap.mappingKeyFor(entry)]
        val mapped = card?.enabled == true && (card.listDesignId != null || card.tapDesignId != null)
        val matchesFilter = when (filter) {
            "mapped" -> mapped
            "raw" -> !mapped
            else -> true
        }
        val matchesKind = kindFilter == null || ArtworkKeys.kindOf(entry.url) == kindFilter
        val matchesTag = selectedTag == null || card?.tag == selectedTag
        val matchesQuery = q.isEmpty() ||
            entry.label.lowercase().contains(q) ||
            entry.sha256.contains(q) ||
            entry.context.lowercase().contains(q) ||
            entry.url.lowercase().contains(q) ||
            card?.tag?.lowercase()?.contains(q) == true
        matchesFilter && matchesKind && matchesTag && matchesQuery
    }
}

private fun kindLabel(kind: CardKind): String = when (kind) {
    CardKind.TRANSIT -> "公交卡"
    CardKind.PASS -> "票券"
    CardKind.PAYMENT -> "支付卡"
    CardKind.UNKNOWN -> "未知类型"
}

private fun kindShort(kind: CardKind): String = when (kind) {
    CardKind.TRANSIT -> "公交"
    CardKind.PASS -> "票券"
    CardKind.PAYMENT -> "支付"
    CardKind.UNKNOWN -> "未知"
}

private fun kindIcon(kind: CardKind): Int = when (kind) {
    CardKind.TRANSIT -> R.drawable.ic_ui_dashboard
    CardKind.PASS -> R.drawable.ic_ui_bookmark
    CardKind.PAYMENT -> R.drawable.ic_ui_card
    CardKind.UNKNOWN -> R.drawable.ic_ui_level_unknown
}

private fun contextLabel(context: String): String = when (context) {
    "list" -> "列表"
    "tap" -> "刷卡"
    "both" -> "列表+刷卡"
    "observe" -> "观察"
    "unknown", "" -> "未标注"
    else -> context
}

/** Human-readable design name: the saved design's own name, falling back to the template label. */
private fun designName(config: BridgeConfig, id: String?): String? {
    if (id == null) return null
    val saved = config.designs[id]?.name?.takeIf { it.isNotBlank() }
    return saved ?: DesignCatalog.label(id.removePrefix("builtin_"))
}

private fun CardDesign?.activeList(): String? = this?.takeIf { it.enabled }?.listDesignId

private fun CardDesign?.activeTap(): String? = this?.takeIf { it.enabled }?.tapDesignId

private fun previewSpec(config: BridgeConfig, card: CardDesign?): DesignSpec? {
    val list = card?.activeList()
    val tap = card?.activeTap()
    return (list ?: tap)?.let { config.designs[it] }
}

internal fun LazyListScope.CardsScreen(ui: CardsUi) {
    val snap = ui.snapshot
    val hasCards = snap != null && snap.seen.isNotEmpty()
    item(key = "cards-header") {
        val seenCount = snap?.seen?.size ?: 0
        val mappedCount = snap?.seen?.count { entry ->
            val c = snap.config.cards[snap.mappingKeyFor(entry)]
            c?.enabled == true && (c.listDesignId != null || c.tapDesignId != null)
        } ?: 0
        val configFailed = snap == null && ui.loadFailed
        val seenFailed = snap != null && !snap.seenHealthy && snap.seen.isEmpty()
        val loadFailed = configFailed || seenFailed
        val staleFailure = snap != null && ui.loadFailed
        WcPageTitle(
            "卡片",
            when {
                configFailed -> "读取卡片列表失败"
                seenFailed -> "读取已识别记录失败"
                else -> "从 Google Wallet 识别到 $seenCount 张卡面"
            },
        )
        Spacer(Modifier.height(12.dp))
        WcHero(
            eyebrow = if (loadFailed) "读取失败" else if (snap?.config?.globalMode == "privacy") "隐私素卡模式开启" else "卡面库",
            headline = when {
                configFailed -> "暂时读不到卡片列表"
                seenFailed -> "暂时读不到已识别记录"
                seenCount == 0 -> "还没有识别到卡片"
                else -> "已换肤 $mappedCount / $seenCount 张"
            },
            message = when {
                configFailed -> "请检查 root 权限后重试；已有的卡面映射不会丢失"
                seenFailed -> "请检查 root 权限后重试；已有的识别记录不会丢失"
                seenCount == 0 -> "打开一次 Google Wallet 浏览卡片，模块会自动识别卡面"
                else -> "其余 ${seenCount - mappedCount} 张保持原卡面；点开任意卡片即可套用模板或自定义设计"
            },
            level = if (mappedCount > 0 && !loadFailed) StatusLevel.OK else StatusLevel.INFO,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        if (staleFailure) {
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取卡片列表失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "当前显示的是上次成功读取的结果；已有卡面映射不会丢失，请检查 root 权限后重新读取",
                        role = ApkUiTextRole.Note,
                    )
                    Spacer(Modifier.height(10.dp))
                    StyleButton(
                        text = "重新读取",
                        icon = R.drawable.ic_ui_refresh,
                        onClick = ui::refresh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (snap != null && !snap.seenHealthy && snap.seen.isNotEmpty()) {
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("已识别记录有部分内容无法读取", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "列表与已换肤计数可能不完整；已有记录没有被改动，请检查 root 权限后重新读取",
                        role = ApkUiTextRole.Note,
                    )
                    Spacer(Modifier.height(10.dp))
                    StyleButton(
                        text = "重新读取",
                        icon = R.drawable.ic_ui_refresh,
                        onClick = ui::refresh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "重新扫描",
                summary = "重新读取已识别的卡面与换肤状态",
                onClick = ui::refresh,
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_palette,
                title = "批量套用内置设计",
                summary = "选择模板与槽位后套用到全部已识别卡片",
                onClick = { ui.showBatch = true },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_lock,
                title = "一键隐私素卡",
                summary = "全局切换无徽标、无卡名的统一素卡，再点恢复",
                onClick = {
                    val next = if (snap?.config?.globalMode == "privacy") "normal" else "privacy"
                    ui.runAction { ui.coordinator.setGlobalMode(next) }
                },
            )
        }
        Spacer(Modifier.height(4.dp))

        SectionHeader("已识别卡片")
        if (snap != null && snap.seen.isNotEmpty()) {
            StyleSearchField(
                query = ui.query,
                onQueryChange = { ui.query = it.take(40) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = "搜索卡名、标签或卡面地址",
            )
            Spacer(Modifier.height(8.dp))
            SegmentedTabs(
                options = listOf("全部", "已换肤", "原图"),
                selectedIndex = when (ui.filter) {
                    "mapped" -> 1
                    "raw" -> 2
                    else -> 0
                },
                onSelect = { idx ->
                    ui.filter = when (idx) {
                        1 -> "mapped"
                        2 -> "raw"
                        else -> "all"
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            val presentKinds = snap.seen.map { ArtworkKeys.kindOf(it.url) }.distinct()
            // Only worth a row when the list actually mixes kinds of cards.
            if (presentKinds.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                ) {
                    (listOf<CardKind?>(null) + CardKind.entries.filter { it in presentKinds }).forEach { kind ->
                        StyleChip(
                            text = if (kind == null) "全部类型" else kindLabel(kind),
                            selected = ui.kindFilter == kind,
                            onClick = { ui.kindFilter = kind },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val allTags = snap.seen
                .mapNotNull { e -> snap.config.cards[snap.mappingKeyFor(e)]?.tag?.takeIf { it.isNotBlank() } }
                .distinct()
            if (allTags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                ) {
                    (listOf<String?>(null) + allTags).forEach { tag ->
                        StyleChip(
                            text = tag ?: "全部标签",
                            selected = ui.selectedTag == tag,
                            onClick = { ui.selectedTag = tag },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (filterCards(snap, ui.query, ui.filter, ui.selectedTag, ui.kindFilter).isEmpty()) {
                GroupCard(Modifier.padding(top = 4.dp)) {
                    GroupBlockColumn(Modifier.fillMaxWidth().padding(18.dp)) {
                        ApkUiKitText("没有符合筛选条件的卡片", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("试试换个关键词，或清除标签 / 状态 / 类型筛选", role = ApkUiTextRole.Note)
                        if (ui.query.isNotBlank() || ui.filter != "all" || ui.selectedTag != null || ui.kindFilter != null) {
                            Spacer(Modifier.height(10.dp))
                            StyleButton(
                                text = "清除筛选条件",
                                icon = R.drawable.ic_ui_close,
                                onClick = {
                                    ui.query = ""
                                    ui.filter = "all"
                                    ui.selectedTag = null
                                    ui.kindFilter = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
    if (hasCards) {
        val visible = filterCards(snap, ui.query, ui.filter, ui.selectedTag, ui.kindFilter)
        // One lazy item per card: with many recognised URLs only on-screen rows are composed.
        items(visible, key = { it.sha256 }) { entry ->
            // Rows slide into place when search / filter / tag changes narrow or widen the list.
            Column(Modifier.wcAnimateItem(this).padding(bottom = 10.dp)) {
                CardEntry(ui = ui, config = snap.config, entry = entry)
            }
        }
    } else if (snap != null) {
        item(key = "cards-empty") {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(18.dp)) {
                    if (!snap.seenHealthy) {
                        ApkUiKitText("读取已识别记录失败", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText("请检查 root 权限后重试；已有的识别记录不会丢失", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(10.dp))
                        StyleButton(
                            text = "重新读取",
                            icon = R.drawable.ic_ui_refresh,
                            onClick = { ui.refresh() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        ApkUiKitText("还没有识别到卡片", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText("请先打开一次 Google Wallet 浏览卡片，模块会自动识别卡面", role = ApkUiTextRole.Note)
                    }
                }
            }
        }
    } else {
        item(key = "cards-loading") {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(18.dp)) {
                    if (ui.loadFailed) {
                        ApkUiKitText("读取卡片列表失败", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText("请检查 root 权限后重试；已有的卡面映射不会丢失", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(10.dp))
                        StyleButton(
                            text = "重新读取",
                            icon = R.drawable.ic_ui_refresh,
                            onClick = { ui.refresh() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        ApkUiKitText("正在读取卡面列表…", role = ApkUiTextRole.Note)
                    }
                }
            }
        }
    }
    item(key = "cards-footer") { Spacer(Modifier.height(90.dp)) }
}

/** Small neutral capsule for card attributes (kind, tag, rotation, hash context). */
@Composable
private fun InfoPill(text: String, modifier: Modifier = Modifier, icon: Int? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.clip(RoundedCornerShape(50)).background(scheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            StyleIcon(icon = icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun CardEntry(ui: CardsUi, config: BridgeConfig, entry: SeenEntry) {
    val cardKey = resolveCardMappingKey(config, entry)
    val card = config.cards[cardKey]
    val mapped = card?.enabled == true && (card.listDesignId != null || card.tapDesignId != null)
    val kind = ArtworkKeys.kindOf(entry.url)
    val previewSpec = previewSpec(config, card)
    val listName = designName(config, card.activeList())
    val tapName = designName(config, card.activeTap())

    GroupCard {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WcCardArt(
                    spec = previewSpec,
                    cardKey = cardKey,
                    modifier = Modifier.width(104.dp),
                    originalUrl = entry.url,
                )
                Spacer(Modifier.width(12.dp))
                FColumn(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ApkUiKitText(
                            entry.label,
                            role = ApkUiTextRole.ActionLabel,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(6.dp))
                        StatusTag(
                            text = if (mapped) "已换肤" else "原图",
                            level = if (mapped) StatusLevel.OK else StatusLevel.INFO,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        InfoPill(kindShort(kind), icon = kindIcon(kind))
                        card?.tag?.takeIf { it.isNotBlank() }?.let { InfoPill("#$it") }
                        if (card?.hidden == true) InfoPill("已隐藏", icon = R.drawable.ic_ui_lock)
                        if (!card?.rotateDesignIds.isNullOrEmpty()) InfoPill("轮换×${card.rotateDesignIds.size}")
                    }
                    Spacer(Modifier.height(6.dp))
                    ApkUiKitText(
                        "${entry.sha256.take(8)}… · ${contextLabel(entry.context)}",
                        role = ApkUiTextRole.Note,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (listName != null || tapName != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (listName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyleIcon(R.drawable.ic_ui_palette, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(5.dp))
                            ApkUiKitText("列表 · $listName", role = ApkUiTextRole.Note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (tapName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyleIcon(R.drawable.ic_ui_card, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(5.dp))
                            ApkUiKitText("刷卡 · $tapName", role = ApkUiTextRole.Note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        RowDivider()
        GroupBlock(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleButton(
                    text = "选择卡面",
                    onClick = { ui.selectCard(entry) },
                    primary = true,
                    modifier = Modifier.weight(1f),
                )
                if (!card?.history.isNullOrEmpty()) {
                    StyleButton(
                        text = "回退",
                        onClick = { ui.runAction { ui.coordinator.rollback(cardKey) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (card?.enabled == true) {
                    StyleButton(
                        text = "还原",
                        onClick = { ui.runAction { ui.coordinator.restore(cardKey) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Bottom sheets and full-screen editors for the cards tab. Rendered outside the lazy list (from
 * the root Box) so they are not tied to a list item that scrolls away or gets recycled.
 */
@Composable
internal fun CardsOverlays(ui: CardsUi) {
    val snapshot = ui.snapshot
    ui.selectedCard?.let { card ->
        val config = snapshot?.config
        val cardKey = snapshot?.mappingKeyFor(card) ?: card.sha256
        val currentCard = config?.cards?.get(cardKey)
        val kind = ArtworkKeys.kindOf(card.url)
        val recommended = when (kind) {
            CardKind.TRANSIT -> "mesh"
            CardKind.PASS -> "prism"
            else -> "gradient"
        }
        StyleBottomSheet(
            title = "为 ${card.label.let { if (it.length > 14) it.take(12) + "…" else it }} 选择卡面",
            onDismissRequest = { ui.selectedCard = null },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WcCardArt(
                        spec = config?.let { previewSpec(it, currentCard) },
                        cardKey = cardKey,
                        modifier = Modifier.width(128.dp),
                        originalUrl = card.url,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText("当前卡面预览", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText(
                            if (currentCard?.hidden == true) "这张卡当前显示隐私素卡" else "未套用时显示原卡面；选择下方设计后立即生效",
                            role = ApkUiTextRole.Note,
                        )
                        Spacer(Modifier.height(6.dp))
                        InfoPill(kindLabel(kind), icon = kindIcon(kind))
                    }
                }
                Spacer(Modifier.height(14.dp))

                ApkUiKitText("套用到哪个槽位", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                SegmentedTabs(
                    options = listOf("列表", "刷卡", "两者"),
                    selectedIndex = when (ui.slot) {
                        "tap" -> 1
                        "both" -> 2
                        else -> 0
                    },
                    onSelect = { idx -> ui.slot = listOf("list", "tap", "both")[idx] },
                )
                Spacer(Modifier.height(10.dp))
                StyleButton(
                    text = "推荐模板：${DesignCatalog.label(recommended)}（${kindLabel(kind)}）",
                    icon = R.drawable.ic_ui_play,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val slot = ui.slot
                        ui.selectedCard = null
                        ui.runAction {
                            val designId = ui.coordinator.ensureBuiltinTemplate(recommended)
                            ui.coordinator.apply(cardKey, designId, slot = slot)
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText("单卡隐藏", role = ApkUiTextRole.ActionLabel)
                        ApkUiKitText("仅这张卡显示隐私素卡，其他卡不受影响", role = ApkUiTextRole.Note)
                    }
                    Spacer(Modifier.width(8.dp))
                    StyleSwitch(
                        checked = currentCard?.hidden == true,
                        onCheckedChange = { hidden ->
                            ui.runAction { ui.coordinator.setCardHidden(cardKey, hidden) }
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))

                ApkUiKitText("内置设计", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                WcTemplateGrid(
                    templateIds = DesignCatalog.ids,
                    onPick = { templateId ->
                        val slot = ui.slot
                        ui.selectedCard = null
                        ui.runAction {
                            val designId = ui.coordinator.ensureBuiltinTemplate(templateId)
                            ui.coordinator.apply(cardKey, designId, slot = slot)
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                StyleButton(
                    text = "自定义设计",
                    icon = R.drawable.ic_ui_edit,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ui.selectedCard = null
                        ui.editorPhoto = null
                        ui.editorCard = card
                    },
                )
                Spacer(Modifier.height(8.dp))
                StyleButton(
                    text = "从素材库选图",
                    icon = R.drawable.ic_ui_download,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ui.selectedCard = null
                        ui.libraryCard = card
                    },
                )
                Spacer(Modifier.height(14.dp))

                StyleTextField(
                    value = ui.tagDraft,
                    onValueChange = { ui.tagDraft = it.take(16) },
                    label = "卡片标签（如 主力 / 公交，用于搜索）",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                StyleButton(
                    text = "保存标签",
                    icon = R.drawable.ic_ui_bookmark,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { ui.runAction { ui.coordinator.setCardTag(cardKey, ui.tagDraft) } },
                )
                Spacer(Modifier.height(16.dp))

                ApkUiKitText("多设计轮换（每日按日期切换，已选 ${ui.rotateDraft.size}）", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                WcTemplateGrid(
                    templateIds = DesignCatalog.ids,
                    selected = { it in ui.rotateDraft },
                    badgeOf = { if (it in ui.rotateDraft) "已选" else null },
                    onPick = { templateId ->
                        ui.rotateDraft = if (templateId in ui.rotateDraft) ui.rotateDraft - templateId else ui.rotateDraft + templateId
                    },
                )
                Spacer(Modifier.height(10.dp))
                StyleButton(
                    text = if (ui.rotateDraft.isEmpty()) "关闭轮换" else "保存轮换（${ui.rotateDraft.size} 个设计）",
                    icon = R.drawable.ic_ui_refresh,
                    primary = ui.rotateDraft.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { ui.runAction { ui.coordinator.setCardRotation(cardKey, ui.rotateDraft) } },
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (ui.showBatch) {
        val snap = ui.snapshot
        StyleBottomSheet(title = "批量套用内置设计", onDismissRequest = { ui.showBatch = false }) {
            Column(Modifier.fillMaxWidth()) {
                ApkUiKitText("套用到哪个槽位", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                SegmentedTabs(
                    options = listOf("列表", "刷卡", "两者"),
                    selectedIndex = when (ui.batchSlot) {
                        "tap" -> 1
                        "both" -> 2
                        else -> 0
                    },
                    onSelect = { idx -> ui.batchSlot = listOf("list", "tap", "both")[idx] },
                )
                Spacer(Modifier.height(12.dp))
                ApkUiKitText("选择模板（将套用到 ${snap?.seen?.size ?: 0} 张卡片）", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                WcTemplateGrid(
                    templateIds = DesignCatalog.ids,
                    onPick = { templateId ->
                        val entries = snap?.seen.orEmpty()
                        val chosenSlot = ui.batchSlot
                        ui.showBatch = false
                        ui.runAction {
                            val designId = ui.coordinator.ensureBuiltinTemplate(templateId)
                            var ok = 0
                            entries.forEach { entry ->
                                val key = snap?.let { it.mappingKeyFor(entry) } ?: entry.sha256
                                if (ui.coordinator.apply(key, designId, slot = chosenSlot).ok) ok++
                            }
                            ApplyResult(ok > 0, if (ok > 0) "已批量套用 ${DesignCatalog.label(templateId)} · $ok 张" else "没有可套用的卡片")
                        }
                    },
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    ui.libraryCard?.let { card ->
        LibraryScreen(
            toast = ui.toast,
            onDismiss = { ui.libraryCard = null },
            onPicked = { path ->
                ui.libraryCard = null
                ui.editorPhoto = path
                ui.editorCard = card
            },
        )
    }

    ui.editorCard?.let { card ->
        val editorKey = snapshot?.mappingKeyFor(card) ?: card.sha256
        DesignEditorScreen(
            cardKey = editorKey,
            cardLabel = card.label,
            artUrl = card.url,
            slot = ui.slot,
            coordinator = ui.coordinator,
            stateStore = ui.stateStore,
            toast = ui.toast,
            onDismiss = { ui.editorCard = null; ui.editorPhoto = null },
            onRefresh = ui::refresh,
            initialPhotoPath = ui.editorPhoto,
        )
    }
}

private fun List<SeenEntry>.dedupByKey(): List<SeenEntry> =
    distinctBy { it.sha256 }.sortedByDescending { it.seenAt }
