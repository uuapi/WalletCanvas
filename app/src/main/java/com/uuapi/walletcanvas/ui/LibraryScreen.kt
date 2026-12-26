package com.uuapi.walletcanvas.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiErrorBlock
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiLoadMoreFooter
import com.uuapi.apkuikit.ApkUiNotice
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.EmptyState
import com.uuapi.apkuikit.NoticeTone
import com.uuapi.apkuikit.Pill
import com.uuapi.apkuikit.SegmentedTabs
import com.uuapi.apkuikit.SkeletonBlock
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.StyleFilterChipRow
import com.uuapi.apkuikit.StyleSearchField
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.motionEnabled
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.library.CardLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val PAGE_SIZE = 24

/** Brand chip label -> value used by the Cardentify index. */
private val BRAND_FILTERS = listOf(
    "银联" to "UnionPay",
    "Visa" to "VISA",
    "Mastercard" to "Mastercard",
    "AMEX" to "AMEX",
    "JCB" to "JCB",
)

/** Card type chip label -> value used by the Cardentify index. */
private val TYPE_FILTERS = listOf(
    "借记卡" to "Debit",
    "信用卡" to "Credit",
    "预付卡" to "Prepaid",
)

/**
 * Online card-art library backed by Cardentify (full cached index + local filters) and CardArt
 * (keyword search). Built from ApkUiKit components: segmented tabs, search field, filter chips,
 * adaptive grid tiles, skeleton placeholders, empty / error blocks and a load-more footer.
 */
@Composable
fun LibraryScreen(
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onPicked: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheDir = remember { File(context.cacheDir, "library") }
    val filesDir = remember { File(context.filesDir, "library") }

    var sourceIndex by remember { mutableIntStateOf(0) } // 0 = Cardentify, 1 = CardArt
    var query by remember { mutableStateOf("") }
    var index by remember { mutableStateOf<List<CardLibrary.LibraryItem>>(emptyList()) }
    var artItems by remember { mutableStateOf<List<CardLibrary.LibraryItem>>(emptyList()) }
    var selectedBrands by remember { mutableStateOf(emptySet<String>()) }
    var selectedTypes by remember { mutableStateOf(emptySet<String>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchedArt by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(PAGE_SIZE) }
    var picking by remember { mutableStateOf<String?>(null) }

    fun loadCardentify(force: Boolean) {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val items = withContext(Dispatchers.IO) { CardLibrary.cardentifyIndex(cacheDir, force) }
            loading = false
            if (items.isEmpty()) {
                error = "无法获取 Cardentify 列表，请检查网络后重试"
            } else {
                index = items
                limit = PAGE_SIZE
            }
        }
    }

    LaunchedEffect(Unit) { loadCardentify(false) }

    fun searchCardArt() {
        if (loading) return
        loading = true
        error = null
        val q = query.trim()
        scope.launch {
            val items = withContext(Dispatchers.IO) { CardLibrary.searchCardArt(q) }
            loading = false
            artItems = items
            searchedArt = true
            limit = PAGE_SIZE
            if (items.isEmpty()) error = "CardArt 没有匹配结果，或网络不可用"
        }
    }

    fun pick(item: CardLibrary.LibraryItem) {
        if (picking != null) return
        picking = item.id
        scope.launch {
            val file = withContext(Dispatchers.IO) { CardLibrary.download(item, filesDir) }
            picking = null
            if (file == null) {
                toast.error("下载失败，请检查网络后重试")
            } else {
                toast.success("已下载「${item.title.take(14)}」")
                onPicked(file.absolutePath)
            }
        }
    }

    // Cardentify: local filter by query + brand/type chips. CardArt already filtered server side.
    val brandWanted = selectedBrands.mapNotNull { label -> BRAND_FILTERS.firstOrNull { it.first == label }?.second }.toSet()
    val typeWanted = selectedTypes.mapNotNull { label -> TYPE_FILTERS.firstOrNull { it.first == label }?.second }.toSet()
    val cardentifyItems = remember(index, query, selectedBrands, selectedTypes) {
        CardLibrary.filterItems(index, query).filter { item ->
            (brandWanted.isEmpty() || item.brand in brandWanted) &&
                (typeWanted.isEmpty() || item.cardType in typeWanted)
        }
    }
    val results = if (sourceIndex == 0) cardentifyItems else artItems
    val visible = results.take(limit)
    val isCardentify = sourceIndex == 0

    LaunchedEffect(query, selectedBrands, selectedTypes, sourceIndex) { limit = PAGE_SIZE }

    StyleBottomSheet(title = "卡面素材库", onDismissRequest = onDismiss, skipPartiallyExpanded = true) {
        Column(Modifier.fillMaxWidth()) {
            ApkUiNotice(
                message = "素材仅供个人学习交流，严禁商用；卡面版权归发卡行或上传者。",
                title = "来源与版权",
                tone = NoticeTone.WARNING,
            )
            Spacer(Modifier.height(10.dp))
            SegmentedTabs(
                options = listOf("Cardentify 图库", "CardArt 搜索"),
                selectedIndex = sourceIndex,
                onSelect = { idx ->
                    if (idx != sourceIndex) {
                        sourceIndex = idx
                        error = null
                        limit = PAGE_SIZE
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            StyleSearchField(
                query = query,
                onQueryChange = { query = it.take(40) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = if (isCardentify) "搜索卡名 / 发卡行 / 品牌 / BIN"
                else "输入关键词（如 visa、招行）后回车搜索",
                onSearch = { if (!isCardentify) searchCardArt() },
            )
            Spacer(Modifier.height(8.dp))

            if (isCardentify) {
                StyleFilterChipRow(
                    options = BRAND_FILTERS.map { it.first },
                    selected = selectedBrands,
                    onSelectionChange = { selectedBrands = it },
                    multiSelect = false,
                    allowDeselect = true,
                )
                Spacer(Modifier.height(6.dp))
                StyleFilterChipRow(
                    options = TYPE_FILTERS.map { it.first },
                    selected = selectedTypes,
                    onSelectionChange = { selectedTypes = it },
                    multiSelect = false,
                    allowDeselect = true,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ApkUiKitText(
                        "共 ${index.size} 张 · 匹配 ${cardentifyItems.size} 张",
                        role = ApkUiTextRole.Note,
                        modifier = Modifier.weight(1f),
                    )
                    StyleButton(
                        text = "刷新列表",
                        icon = R.drawable.ic_ui_refresh,
                        enabled = !loading,
                        loading = loading,
                        onClick = { loadCardentify(true) },
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ApkUiKitText(
                        if (searchedArt) "CardArt 搜索结果 ${artItems.size} 条" else "CardArt 需先输入关键词搜索",
                        role = ApkUiTextRole.Note,
                        modifier = Modifier.weight(1f),
                    )
                    StyleButton(
                        text = "搜索",
                        icon = R.drawable.ic_ui_search,
                        primary = true,
                        enabled = !loading && query.isNotBlank(),
                        loading = loading,
                        onClick = { searchCardArt() },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            Box(Modifier.fillMaxWidth().height(392.dp)) {
                when {
                    loading && results.isEmpty() -> {
                        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            ApkUiKitText("正在加载卡面库…", role = ApkUiTextRole.Note)
                            Spacer(Modifier.height(8.dp))
                            SkeletonBlock(Modifier.fillMaxWidth().height(150.dp))
                            Spacer(Modifier.height(8.dp))
                            SkeletonBlock(Modifier.fillMaxWidth().height(150.dp))
                        }
                    }

                    error != null && results.isEmpty() -> {
                        ApkUiErrorBlock(
                            message = error ?: "",
                            modifier = Modifier.fillMaxWidth(),
                            onRetry = { if (isCardentify) loadCardentify(true) else searchCardArt() },
                        )
                    }

                    results.isEmpty() -> {
                        EmptyState(
                            icon = com.uuapi.apkuikit.R.drawable.ic_apkuikit_empty,
                            title = if (isCardentify) "没有匹配的卡面" else "还没有搜索结果",
                            modifier = Modifier.fillMaxWidth(),
                            description = if (isCardentify) "换个关键词，或清除品牌 / 类型筛选再试"
                            else "输入银行名、卡名或关键词后回车搜索",
                        )
                    }

                    else -> {
                        ApkUiUIKitGrid(
                            results = results,
                            visible = visible,
                            picking = picking,
                            limit = limit,
                            onPick = { pick(it) },
                            onLoadMore = { limit += PAGE_SIZE },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ApkUiUIKitGrid(
    results: List<CardLibrary.LibraryItem>,
    visible: List<CardLibrary.LibraryItem>,
    picking: String?,
    limit: Int,
    onPick: (CardLibrary.LibraryItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    ApkUiAdaptiveGridWrapper {
        items(visible, key = { it.source + "_" + it.id }) { item ->
            LibraryCardTile(item = item, picking = picking == item.id, onClick = { onPick(item) })
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            when {
                results.size > limit -> ApkUiLoadMoreFooter(
                    loadingMore = false,
                    endReached = false,
                    onLoadMore = onLoadMore,
                )
                else -> ApkUiKitText(
                    "已显示全部 ${results.size} 张，点击任意卡面下载并进入编辑",
                    role = ApkUiTextRole.Note,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
            }
        }
    }
}

/** Thin wrapper so the library grid keeps a fixed viewport inside the bottom sheet. */
@Composable
private fun ApkUiAdaptiveGridWrapper(content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) {
    com.uuapi.apkuikit.ApkUiAdaptiveGrid(
        modifier = Modifier.fillMaxSize(),
        minCellWidth = 150.dp,
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun LibraryCardTile(
    item: CardLibrary.LibraryItem,
    picking: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerHigh)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .clickable(enabled = !picking, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.58f)) {
            LibraryThumb(url = item.thumbUrl, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)))
            Pill(
                text = item.source,
                container = scheme.scrim.copy(alpha = 0.55f),
                content = scheme.inverseOnSurface,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            )
            if (picking) {
                Box(
                    modifier = Modifier.fillMaxSize().background(scheme.scrim.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    WcSpinner(color = scheme.inverseOnSurface)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            ApkUiKitText(item.title, role = ApkUiTextRole.ActionLabel, maxLines = 2)
            val sub = listOf(item.issuer, item.brand, item.cardType, item.country)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                ApkUiKitText(sub, role = ApkUiTextRole.Note, maxLines = 1)
            }
            if (item.bin.isNotBlank()) {
                ApkUiKitText("BIN ${item.bin}", role = ApkUiTextRole.Note, maxLines = 1)
            }
        }
    }
}

@Composable
private fun LibraryThumb(url: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = LibraryThumbCache.get(url),
        key1 = url,
    ) {
        if (value == null && url.isNotBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                val bytes = CardLibrary.fetchBytes(url) ?: return@withContext null
                decodeScaled(bytes, maxWidth = 360)?.asImageBitmap()
            }
            if (loaded != null) {
                LibraryThumbCache.put(url, loaded)
                value = loaded
            }
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private object LibraryThumbCache {
    private const val MAX = 64
    private val map = object : LinkedHashMap<String, ImageBitmap>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > MAX
    }

    @Synchronized
    fun get(url: String): ImageBitmap? = map[url]

    @Synchronized
    fun put(url: String, bitmap: ImageBitmap) {
        map[url] = bitmap
    }
}

private fun decodeScaled(bytes: ByteArray, maxWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
}


/**
 * Small rotating brand-coloured ring used as a lightweight loading indicator. It stays still
 * (the icon alone still reads as busy next to the loading copy) when motion is reduced.
 */
@Composable
internal fun WcSpinner(size: Int = 22, color: Color = MaterialTheme.colorScheme.onPrimary) {
    val angle = if (motionEnabled()) {
        val transition = rememberInfiniteTransition(label = "wc-spinner")
        val a by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "wc-spinner-angle",
        )
        a
    } else {
        0f
    }
    StyleIcon(
        icon = R.drawable.ic_ui_refresh,
        contentDescription = null,
        modifier = Modifier.size(size.dp).rotate(angle),
        tint = color,
    )
}
