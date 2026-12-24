package com.uuapi.walletcanvas.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.library.CardLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val PAGE_SIZE = 24

/**
 * Online card-art library backed by Cardentify (full index) and CardArt (keyword search).
 * Images are downloaded one at a time on demand and only stored in the app's private dir.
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

    var source by remember { mutableStateOf(CardLibrary.SOURCE_CARDENTIFY) }
    var query by remember { mutableStateOf("") }
    var index by remember { mutableStateOf<List<CardLibrary.LibraryItem>>(emptyList()) }
    var results by remember { mutableStateOf<List<CardLibrary.LibraryItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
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
                results = CardLibrary.filterItems(items, query)
                limit = PAGE_SIZE
            }
        }
    }

    LaunchedEffect(Unit) { loadCardentify(false) }

    LaunchedEffect(query, source, index) {
        if (source == CardLibrary.SOURCE_CARDENTIFY) {
            results = CardLibrary.filterItems(index, query)
            limit = PAGE_SIZE
        }
    }

    fun searchCardArt() {
        if (loading) return
        loading = true
        error = null
        val q = query.trim()
        scope.launch {
            val items = withContext(Dispatchers.IO) { CardLibrary.searchCardArt(q) }
            loading = false
            results = items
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

    StyleBottomSheet(title = "卡面素材库", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            ApkUiKitText(
                "来源：Cardentify / CardArt，仅供个人学习交流使用，严禁商用；卡面版权归发卡行或上传者。",
                role = ApkUiTextRole.Note,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (source == CardLibrary.SOURCE_CARDENTIFY) {
                    Button(onClick = { source = CardLibrary.SOURCE_CARDENTIFY }, modifier = Modifier.weight(1f)) {
                        Text("Cardentify 图库")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            source = CardLibrary.SOURCE_CARDENTIFY
                            error = null
                            results = CardLibrary.filterItems(index, query)
                            limit = PAGE_SIZE
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Cardentify 图库") }
                }
                if (source == CardLibrary.SOURCE_CARDART) {
                    Button(onClick = { source = CardLibrary.SOURCE_CARDART }, modifier = Modifier.weight(1f)) {
                        Text("CardArt 搜索")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            source = CardLibrary.SOURCE_CARDART
                            results = emptyList()
                            error = null
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("CardArt 搜索") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(32) },
                    label = {
                        Text(
                            if (source == CardLibrary.SOURCE_CARDENTIFY) "搜索名称 / 发卡行 / 品牌 / BIN"
                            else "输入关键词后搜索（如 visa、招行）",
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (source == CardLibrary.SOURCE_CARDART) {
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { searchCardArt() }, enabled = !loading && query.isNotBlank()) { Text("搜索") }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (loading) {
                    ApkUiKitText("正在加载…", role = ApkUiTextRole.Note)
                } else if (error != null) {
                    ApkUiKitText(error ?: "", role = ApkUiTextRole.Note)
                } else if (source == CardLibrary.SOURCE_CARDENTIFY) {
                    ApkUiKitText(
                        "共 ${index.size} 张，匹配 ${results.size} 张" + if (query.isNotBlank()) "（关键词：$query）" else "",
                        role = ApkUiTextRole.Note,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { loadCardentify(true) }) { Text("刷新列表") }
                } else {
                    ApkUiKitText("CardArt 搜索结果 ${results.size} 条", role = ApkUiTextRole.Note)
                }
            }
            Spacer(Modifier.height(4.dp))

            if (source == CardLibrary.SOURCE_CARDART && results.isEmpty() && !loading && error == null) {
                ApkUiKitText("CardArt 需要先输入关键词再点「搜索」。", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
            }

            val visible = results.take(limit)
            visible.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LibraryThumb(url = item.thumbUrl)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText(item.title, role = ApkUiTextRole.ActionLabel, maxLines = 2)
                        val meta = buildList {
                            if (item.issuer.isNotBlank()) add(item.issuer)
                            if (item.brand.isNotBlank()) add(item.brand)
                            if (item.cardType.isNotBlank()) add(item.cardType)
                            if (item.country.isNotBlank()) add(item.country)
                            if (item.bin.isNotBlank()) add("BIN ${item.bin}")
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            ApkUiKitText(meta, role = ApkUiTextRole.Note, maxLines = 2)
                        }
                        ApkUiKitText("来源 ${item.source}", role = ApkUiTextRole.Note)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (picking == item.id) {
                        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.width(76.dp)) { Text("下载中") }
                    } else {
                        Button(onClick = { pick(item) }, modifier = Modifier.width(76.dp)) { Text("使用") }
                    }
                }
            }

            if (results.size > limit) {
                OutlinedButton(
                    onClick = { limit += PAGE_SIZE },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("加载更多（已显示 ${visible.size} / ${results.size}）") }
                Spacer(Modifier.height(6.dp))
            }
            if (source == CardLibrary.SOURCE_CARDENTIFY && results.isEmpty() && !loading && error == null) {
                ApkUiKitText("没有匹配的卡面，换个关键词试试。", role = ApkUiTextRole.Note)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LibraryThumb(url: String) {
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
        modifier = Modifier
            .size(width = 96.dp, height = 64.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { image ->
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
