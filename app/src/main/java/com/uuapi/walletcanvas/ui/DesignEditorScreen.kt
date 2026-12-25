package com.uuapi.walletcanvas.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleColorPicker
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private data class EditorSnapshot(
    val templateId: String,
    val photoPath: String?,
    val brightness: Float,
    val shade: Float,
    val showName: Boolean,
    val cardName: String,
    val accent: Boolean,
    val preserveOriginal: Boolean,
    val originalPath: String?,
    val tintEnabled: Boolean,
    val tintColor: Int,
    val layers: List<LayerSpec>,
    val selectedLayer: Int,
    val gradientStart: Int,
    val gradientEnd: Int,
    val gradientAngle: Float,
    val showOriginal: Boolean,
    val mosaicRects: List<MosaicRect>,
    val selectedMosaic: Int,
    val photoRotation: Int,
    val photoFlip: Boolean,
    val shine: Boolean,
    val borderColor: Int,
    val borderWidth: Float,
    val badgeTopFraction: Float,
)

/**
 * Design editor: template or photo base, brightness/shade/card name, layers, original badge
 * retention, photo tint, live preview, recipe copy/paste, PNG export and apply to a card slot.
 */
@Composable
fun DesignEditorScreen(
    cardKey: String,
    cardLabel: String,
    artUrl: String,
    slot: String,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    initialPhotoPath: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var templateId by remember { mutableStateOf("gradient") }
    var photoPath by remember { mutableStateOf(initialPhotoPath) }
    var showLibrary by remember { mutableStateOf(false) }
    var brightness by remember { mutableFloatStateOf(1f) }
    var shade by remember { mutableFloatStateOf(0f) }
    var showName by remember { mutableStateOf(true) }
    var cardName by remember { mutableStateOf(cardLabel.take(24)) }
    var accent by remember { mutableStateOf(false) }
    var preserveOriginal by remember { mutableStateOf(false) }
    var originalPath by remember { mutableStateOf<String?>(null) }
    var tintEnabled by remember { mutableStateOf(false) }
    var tintColor by remember { mutableIntStateOf(0) }
    var layers by remember { mutableStateOf(listOf<LayerSpec>()) }
    var selectedLayer by remember { mutableIntStateOf(-1) }
    var gradientStart by remember { mutableIntStateOf(0xFF4F46E5.toInt()) }
    var gradientEnd by remember { mutableIntStateOf(0xFF22D3EE.toInt()) }
    var gradientAngle by remember { mutableFloatStateOf(45f) }
    var showOriginal by remember { mutableStateOf(false) }
    var mosaicRects by remember { mutableStateOf(listOf<MosaicRect>()) }
    var selectedMosaic by remember { mutableIntStateOf(-1) }
    var photoRotation by remember { mutableIntStateOf(0) }
    var photoFlip by remember { mutableStateOf(false) }
    var shine by remember { mutableStateOf(false) }
    var borderColor by remember { mutableIntStateOf(0) }
    var borderWidth by remember { mutableFloatStateOf(0.012f) }
    var badgeTopFraction by remember { mutableFloatStateOf(0.24f) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var undoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }
    var redoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }
    var pendingUndo by remember { mutableStateOf<EditorSnapshot?>(null) }
    var favorites by remember { mutableStateOf(stateStore.favoriteTemplates) }
    var recent by remember { mutableStateOf(stateStore.recentTemplates) }
    // One design id per editor session: pressing "保存并应用" repeatedly updates the same
    // design instead of piling up a new custom_<timestamp> entry on every tap.
    val draftId = remember { "custom_${System.currentTimeMillis()}" }

    fun snapshot(): EditorSnapshot = EditorSnapshot(
        templateId, photoPath, brightness, shade, showName, cardName, accent,
        preserveOriginal, originalPath, tintEnabled, tintColor, layers, selectedLayer,
        gradientStart, gradientEnd, gradientAngle, showOriginal, mosaicRects, selectedMosaic,
        photoRotation, photoFlip, shine, borderColor, borderWidth, badgeTopFraction,
    )

    fun restore(s: EditorSnapshot) {
        templateId = s.templateId
        photoPath = s.photoPath
        brightness = s.brightness
        shade = s.shade
        showName = s.showName
        cardName = s.cardName
        accent = s.accent
        preserveOriginal = s.preserveOriginal
        originalPath = s.originalPath
        tintEnabled = s.tintEnabled
        tintColor = s.tintColor
        layers = s.layers
        selectedLayer = s.selectedLayer
        gradientStart = s.gradientStart
        gradientEnd = s.gradientEnd
        gradientAngle = s.gradientAngle
        showOriginal = s.showOriginal
        mosaicRects = s.mosaicRects
        selectedMosaic = s.selectedMosaic
        photoRotation = s.photoRotation
        photoFlip = s.photoFlip
        shine = s.shine
        borderColor = s.borderColor
        borderWidth = s.borderWidth
        badgeTopFraction = s.badgeTopFraction
    }

    fun pushUndo() {
        undoStack = (undoStack + snapshot()).takeLast(20)
        redoStack = emptyList()
    }

    fun beginSlider() {
        if (pendingUndo == null) pendingUndo = snapshot()
    }

    fun endSlider() {
        pendingUndo?.let { undoStack = (undoStack + it).takeLast(20) }
        pendingUndo = null
        redoStack = emptyList()
    }

    fun undo() {
        val prev = undoStack.lastOrNull() ?: return
        redoStack = redoStack + snapshot()
        undoStack = undoStack.dropLast(1)
        restore(prev)
    }

    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        undoStack = undoStack + snapshot()
        redoStack = redoStack.dropLast(1)
        restore(next)
    }

    fun currentSpec(id: String, updatedAt: Long): DesignSpec = DesignSpec(
        id = id,
        name = if (cardName.isNotBlank()) cardName else "自定义卡面",
        templateId = if (photoPath != null) "custom" else templateId,
        sourcePath = photoPath,
        layers = layers,
        brightness = brightness,
        shade = shade,
        showCardName = showName,
        cardName = cardName,
        preserveOriginalBadge = preserveOriginal && originalPath != null,
        originalPath = if (preserveOriginal) originalPath else null,
        tintColor = if (tintEnabled) tintColor else 0,
        accentFromCard = accent,
        gradientStart = gradientStart,
        gradientEnd = gradientEnd,
        gradientAngle = gradientAngle,
        mosaicRects = mosaicRects,
        photoRotation = photoRotation,
        photoFlip = photoFlip,
        shine = shine,
        borderColor = if (borderColor != 0) borderColor else 0,
        borderWidth = if (borderColor != 0) borderWidth else 0f,
        badgeTopFraction = badgeTopFraction,
        updatedAt = updatedAt,
    )

    fun updateLayer(transform: (LayerSpec) -> LayerSpec) {
        if (selectedLayer !in layers.indices) return
        layers = layers.mapIndexed { index, layer -> if (index == selectedLayer) transform(layer) else layer }
    }

    fun updateMosaic(transform: (MosaicRect) -> MosaicRect) {
        if (selectedMosaic !in mosaicRects.indices) return
        mosaicRects = mosaicRects.mapIndexed { index, rect -> if (index == selectedMosaic) transform(rect) else rect }
    }

    fun applyRecipe(parsed: DesignSpec) {
        templateId = parsed.templateId
        photoPath = null
        brightness = parsed.brightness
        shade = parsed.shade
        showName = parsed.showCardName
        cardName = parsed.cardName
        accent = parsed.accentFromCard
        layers = parsed.layers
        selectedLayer = -1
        mosaicRects = parsed.mosaicRects
        selectedMosaic = -1
        gradientStart = if (parsed.gradientStart != 0) parsed.gradientStart else gradientStart
        gradientEnd = if (parsed.gradientEnd != 0) parsed.gradientEnd else gradientEnd
        gradientAngle = parsed.gradientAngle
        shine = parsed.shine
        borderColor = parsed.borderColor
        borderWidth = if (parsed.borderWidth > 0f) parsed.borderWidth else borderWidth
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val info = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "designs").apply { mkdirs() }
                        val dest = File(dir, "src_${System.currentTimeMillis()}.img")
                        val input = context.contentResolver.openInputStream(uri) ?: error("无法打开图片")
                        input.use { src -> dest.outputStream().use { src.copyTo(it) } }
                        val color = decodeDominantColor(dest.absolutePath)
                        dest.absolutePath to color
                    }.getOrNull()
                }
                if (info != null) {
                    photoPath = info.first
                    if (info.second != 0) {
                        tintColor = info.second
                    }
                    toast.success("照片已导入")
                } else {
                    toast.error("导入照片失败")
                }
            }
        }
    }

    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "stickers").apply { mkdirs() }
                        val dest = File(dir, "sticker_${System.currentTimeMillis()}.img")
                        val input = context.contentResolver.openInputStream(uri) ?: error("无法打开图片")
                        input.use { src -> dest.outputStream().use { src.copyTo(it) } }
                        dest.absolutePath
                    }.getOrNull()
                }
                if (copied != null) {
                    pushUndo()
                    layers = layers + LayerSpec(
                        name = "贴纸",
                        kind = "image",
                        imagePath = copied,
                        x = 0.1f,
                        y = 0.1f,
                        scale = 1f,
                    )
                    selectedLayer = layers.lastIndex
                    toast.success("贴纸已添加")
                } else {
                    toast.error("导入贴纸失败")
                }
            }
        }
    }

    LaunchedEffect(
        templateId, photoPath, brightness, shade, showName, cardName, accent,
        preserveOriginal, originalPath, tintEnabled, tintColor, layers,
        gradientStart, gradientEnd, gradientAngle, showOriginal, mosaicRects,
        photoRotation, photoFlip, shine, borderColor, borderWidth, badgeTopFraction,
    ) {
        if (showOriginal && originalPath != null) {
            val original = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(originalPath) }.getOrNull()
            }
            preview = original?.asImageBitmap()
        } else {
            val spec = currentSpec("preview", updatedAt = 0L)
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { ArtworkComposer.composeCard(spec, cardKey) }.getOrNull()
            }
            preview = bitmap?.asImageBitmap()
        }
    }

    fun exportAndShare() {
        if (busy) return
        busy = true
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val spec = currentSpec("export_${System.currentTimeMillis()}", System.currentTimeMillis())
                    val bitmap = ArtworkComposer.composeCard(spec, cardKey)
                    saveToGallery(context, bitmap)
                }.getOrNull()
            }
            busy = false
            if (uri != null) {
                toast.success("已导出到相册")
                runCatching {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "分享卡面"))
                }
            } else {
                toast.error("导出失败")
            }
        }
    }

    StyleBottomSheet(title = "编辑卡面 · $cardLabel", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            preview?.let { image ->
                Image(
                    bitmap = image,
                    contentDescription = "卡面预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                )
                Spacer(Modifier.height(10.dp))
            } ?: run {
                ApkUiKitText("正在生成预览…", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(10.dp))
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ApkUiKitText("底图", role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
                TextButton(onClick = { undo() }, enabled = undoStack.isNotEmpty()) { Text("撤销") }
                TextButton(onClick = { redo() }, enabled = redoStack.isNotEmpty()) { Text("重做") }
                TextButton(onClick = {
                    favorites = stateStore.toggleFavoriteTemplate(templateId)
                }) { Text(if (templateId in favorites) "★ 已收藏" else "☆ 收藏") }
            }
            Spacer(Modifier.height(4.dp))
            val orderedIds = remember(favorites, recent) {
                val favs = favorites.filter { it in DesignCatalog.ids }
                val recents = recent.filter { it in DesignCatalog.ids && it !in favs }
                (favs + recents + DesignCatalog.ids.filter { it !in favs && it !in recents }).distinct()
            }
            orderedIds.chunked(4).forEach { rowIds ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    rowIds.forEach { id ->
                        val selected = photoPath == null && templateId == id
                        val label = (if (id in favorites) "★" else "") + DesignCatalog.label(id).take(4)
                        if (selected) {
                            Button(
                                onClick = {
                                    pushUndo(); templateId = id; photoPath = null
                                    stateStore.markTemplateUsed(id); recent = stateStore.recentTemplates
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(label, maxLines = 1) }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    pushUndo(); templateId = id; photoPath = null
                                    stateStore.markTemplateUsed(id); recent = stateStore.recentTemplates
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(label, maxLines = 1) }
                        }
                    }
                    repeat(4 - rowIds.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (templateId == "gradient" && photoPath == null) {
                ApkUiKitText("起始色", role = ApkUiTextRole.Note)
                StyleColorPicker(color = Color(gradientStart), onColorChange = { gradientStart = it.toArgb() })
                ApkUiKitText("结束色", role = ApkUiTextRole.Note)
                StyleColorPicker(color = Color(gradientEnd), onColorChange = { gradientEnd = it.toArgb() })
                ApkUiKitText("渐变角度 ${gradientAngle.toInt()}°", role = ApkUiTextRole.Note)
                Slider(
                    value = gradientAngle,
                    onValueChange = { beginSlider(); gradientAngle = it },
                    onValueChangeFinished = { endSlider() },
                    valueRange = 0f..360f,
                )
            }
            if (tintColor != 0) {
                OutlinedButton(
                    onClick = {
                        pushUndo()
                        gradientStart = tintColor
                        gradientEnd = lighten(tintColor, 0.4f)
                        templateId = "gradient"
                        photoPath = null
                        toast.success("已用照片主色生成渐变模板")
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("用照片主色一键生成双色渐变") }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch("image/*") },
                    modifier = Modifier.weight(1f),
                ) { Text(if (photoPath == null) "导入照片" else "更换照片") }
                OutlinedButton(
                    onClick = { showLibrary = true },
                    modifier = Modifier.weight(1f),
                ) { Text("素材库") }
                if (photoPath != null) {
                    OutlinedButton(
                        onClick = { photoPath = null },
                        modifier = Modifier.weight(1f),
                    ) { Text("改回模板") }
                }
            }
            if (photoPath != null) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { pushUndo(); photoRotation = (photoRotation + 90) % 360 },
                        modifier = Modifier.weight(1f),
                    ) { Text("旋转 90°（$photoRotation°）") }
                    OutlinedButton(
                        onClick = { pushUndo(); photoFlip = !photoFlip },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (photoFlip) "已水平翻转" else "水平翻转") }
                }
            }
            Spacer(Modifier.height(4.dp))
            ApkUiKitText(
                if (photoPath != null) "当前底图：本地照片（Lanczos3 缩放）" else "当前底图：内置模板 $templateId",
                role = ApkUiTextRole.Note,
            )
            Spacer(Modifier.height(12.dp))

            ApkUiKitText("亮度 ${"%.2f".format(brightness)}", role = ApkUiTextRole.Note)
            Slider(
                value = brightness,
                onValueChange = { beginSlider(); brightness = it },
                onValueChangeFinished = { endSlider() },
                valueRange = 0.5f..1.5f,
            )
            ApkUiKitText("阴影 ${"%.2f".format(shade)}", role = ApkUiTextRole.Note)
            Slider(
                value = shade,
                onValueChange = { beginSlider(); shade = it },
                onValueChangeFinished = { endSlider() },
                valueRange = 0f..0.6f,
            )
            Spacer(Modifier.height(8.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ApkUiKitText("显示卡名", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("在卡面左下角叠加文字", role = ApkUiTextRole.Note)
                }
                Switch(checked = showName, onCheckedChange = { showName = it })
            }
            if (showName) {
                OutlinedTextField(
                    value = cardName,
                    onValueChange = { cardName = it.take(24) },
                    label = { Text("卡名文字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ApkUiKitText("保留原卡徽标与圆角", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("下载原卡图，保留顶部徽标区域并作为圆角遮罩", role = ApkUiTextRole.Note)
                }
                Switch(
                    checked = preserveOriginal,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            preserveOriginal = false
                        } else {
                            preserveOriginal = true
                            scope.launch {
                                val path = withContext(Dispatchers.IO) {
                                    val dir = File(context.filesDir, "originals").apply { mkdirs() }
                                    val dest = File(dir, "$cardKey.img")
                                    if (downloadToFile(artUrl, dest)) dest.absolutePath else null
                                }
                                if (path != null) {
                                    originalPath = path
                                    toast.success("已下载原卡图")
                                } else {
                                    preserveOriginal = false
                                    toast.error("下载原卡图失败（可能需要网络或该 URL 已失效）")
                                }
                            }
                        }
                    },
                )
            }
            if (preserveOriginal && originalPath != null) {
                ApkUiKitText("徽标保留比例 ${(badgeTopFraction * 100).toInt()}%", role = ApkUiTextRole.Note)
                Slider(
                    value = badgeTopFraction,
                    onValueChange = { beginSlider(); badgeTopFraction = it },
                    onValueChangeFinished = { endSlider() },
                    valueRange = 0.08f..0.5f,
                )
            }
            if (originalPath != null) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText("预览原图", role = ApkUiTextRole.ActionLabel)
                        ApkUiKitText("切换查看下载的原始卡面，便于对比徽标与圆角", role = ApkUiTextRole.Note)
                    }
                    Switch(checked = showOriginal, onCheckedChange = { showOriginal = it })
                }
            }
            if (tintColor != 0) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ApkUiKitText("叠加照片主色", role = ApkUiTextRole.ActionLabel)
                        ApkUiKitText("提取的主色 #%06X".format(tintColor and 0xFFFFFF), role = ApkUiTextRole.Note)
                    }
                    Switch(checked = tintEnabled, onCheckedChange = { tintEnabled = it })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ApkUiKitText("相似卡防混淆色标", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("按卡片自动生成右上角彩色标记，同银行多卡可区分", role = ApkUiTextRole.Note)
                }
                Switch(checked = accent, onCheckedChange = { accent = it })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ApkUiKitText("卡面光泽", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("叠加斜向高光带", role = ApkUiTextRole.Note)
                }
                Switch(checked = shine, onCheckedChange = { shine = it })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ApkUiKitText("卡面描边", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("沿圆角边缘绘制描边", role = ApkUiTextRole.Note)
                }
                Switch(
                    checked = borderColor != 0,
                    onCheckedChange = { enabled -> borderColor = if (enabled) -1 else 0 },
                )
            }
            if (borderColor != 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        -1 to "白", 0xFF111827.toInt() to "黑", 0xFFF59E0B.toInt() to "金",
                        0xFF3B82F6.toInt() to "蓝", 0xFFEC4899.toInt() to "粉",
                    ).forEach { (color, label) ->
                        TextButton(onClick = { borderColor = color }) { Text(label) }
                    }
                }
                ApkUiKitText("描边宽度 ${"%.3f".format(borderWidth)}", role = ApkUiTextRole.Note)
                Slider(
                    value = borderWidth,
                    onValueChange = { beginSlider(); borderWidth = it },
                    onValueChangeFinished = { endSlider() },
                    valueRange = 0.004f..0.03f,
                )
            }

            Spacer(Modifier.height(12.dp))
            ApkUiKitText("图层（${layers.size}）", role = ApkUiTextRole.Note)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        pushUndo()
                        layers = layers + LayerSpec(name = "文字", kind = "text", text = "TEXT", x = 0.07f, y = 0.2f, size = 0.07f, color = -1)
                        selectedLayer = layers.lastIndex
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("加文字") }
                OutlinedButton(
                    onClick = {
                        pushUndo()
                        layers = layers + LayerSpec(name = "色块", kind = "shape", x = 0.1f, y = 0.75f, color = -1)
                        selectedLayer = layers.lastIndex
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("加色块") }
                OutlinedButton(
                    onClick = {
                        pushUndo()
                        layers = layers + LayerSpec(name = "圆点", kind = "dot", x = 0.86f, y = 0.8f, color = -1)
                        selectedLayer = layers.lastIndex
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("加圆点") }
                OutlinedButton(
                    onClick = { stickerPicker.launch("image/*") },
                    modifier = Modifier.weight(1f),
                ) { Text("加贴纸") }
            }
            layers.forEachIndexed { index, layer ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selectedLayer = index }) {
                        Text(
                            (if (selectedLayer == index) "● " else "○ ") +
                                "${layer.name.ifBlank { layer.kind }} ${layer.text.take(8)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        layers = layers.filterIndexed { i, _ -> i != index }
                        if (selectedLayer == index) selectedLayer = -1
                        else if (selectedLayer > index) selectedLayer--
                    }) { Text("删除") }
                }
            }
            if (selectedLayer in layers.indices) {
                val layer = layers[selectedLayer]
                ApkUiKitText("X ${"%.2f".format(layer.x)}", role = ApkUiTextRole.Note)
                Slider(value = layer.x, onValueChange = { v -> updateLayer { it.copy(x = v) } }, valueRange = 0f..1f)
                ApkUiKitText("Y ${"%.2f".format(layer.y)}", role = ApkUiTextRole.Note)
                Slider(value = layer.y, onValueChange = { v -> updateLayer { it.copy(y = v) } }, valueRange = 0f..1f)
                ApkUiKitText("缩放 ${"%.2f".format(layer.scale)}", role = ApkUiTextRole.Note)
                Slider(value = layer.scale, onValueChange = { v -> updateLayer { it.copy(scale = v) } }, valueRange = 0.3f..3f)
                ApkUiKitText("透明 ${"%.2f".format(layer.alpha)}", role = ApkUiTextRole.Note)
                Slider(value = layer.alpha, onValueChange = { v -> updateLayer { it.copy(alpha = v) } }, valueRange = 0f..1f)
                ApkUiKitText("旋转 ${layer.rotation.toInt()}°", role = ApkUiTextRole.Note)
                Slider(value = layer.rotation, onValueChange = { v -> updateLayer { it.copy(rotation = v) } }, valueRange = 0f..360f)
                if (layer.kind == "image") {
                    ApkUiKitText("贴纸图层：用 X / Y / 缩放 / 旋转 / 透明调整位置与大小", role = ApkUiTextRole.Note)
                }
                if (layer.kind == "text") {
                    OutlinedTextField(
                        value = layer.text,
                        onValueChange = { v -> updateLayer { it.copy(text = v.take(24)) } },
                        label = { Text("图层文字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ApkUiKitText("字号 ${"%.2f".format(layer.size)}", role = ApkUiTextRole.Note)
                    Slider(value = layer.size, onValueChange = { v -> updateLayer { it.copy(size = v) } }, valueRange = 0.03f..0.15f)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ApkUiKitText("粗体", role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
                        Switch(checked = layer.bold, onCheckedChange = { v -> updateLayer { it.copy(bold = v) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ApkUiKitText("文字阴影", role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
                        Switch(checked = layer.shadow, onCheckedChange = { v -> updateLayer { it.copy(shadow = v) } })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("left" to "左对齐", "center" to "居中", "right" to "右对齐").forEach { (value, label) ->
                            if (layer.align == value) {
                                Button(onClick = { updateLayer { it.copy(align = value) } }, modifier = Modifier.weight(1f)) { Text(label) }
                            } else {
                                OutlinedButton(onClick = { updateLayer { it.copy(align = value) } }, modifier = Modifier.weight(1f)) { Text(label) }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("sans" to "无衬线", "serif" to "衬线", "monospace" to "等宽", "cursive" to "手写").forEach { (value, label) ->
                            if (layer.typeface == value) {
                                Button(onClick = { updateLayer { it.copy(typeface = value) } }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
                            } else {
                                OutlinedButton(onClick = { updateLayer { it.copy(typeface = value) } }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        -1 to "白", 0xFF111827.toInt() to "黑", 0xFFEF4444.toInt() to "红",
                        0xFF3B82F6.toInt() to "蓝", 0xFF22C55E.toInt() to "绿", 0xFFF59E0B.toInt() to "橙",
                    ).forEach { (color, label) ->
                        TextButton(onClick = { updateLayer { it.copy(color = color) } }) { Text(label) }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            ApkUiKitText("打码区域（${mosaicRects.size}）", role = ApkUiTextRole.Note)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    mosaicRects = mosaicRects + MosaicRect()
                    selectedMosaic = mosaicRects.lastIndex
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("添加打码区域（底图马赛克）") }
            mosaicRects.forEachIndexed { index, rect ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selectedMosaic = index }) {
                        Text(
                            (if (selectedMosaic == index) "● " else "○ ") +
                                "区域 ${index + 1} · ${"%.2f".format(rect.x)},${"%.2f".format(rect.y)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        mosaicRects = mosaicRects.filterIndexed { i, _ -> i != index }
                        if (selectedMosaic == index) selectedMosaic = -1 else if (selectedMosaic > index) selectedMosaic--
                    }) { Text("删除") }
                }
            }
            if (selectedMosaic in mosaicRects.indices) {
                val rect = mosaicRects[selectedMosaic]
                ApkUiKitText("X ${"%.2f".format(rect.x)}", role = ApkUiTextRole.Note)
                Slider(value = rect.x, onValueChange = { v -> updateMosaic { it.copy(x = v) } }, valueRange = 0f..1f)
                ApkUiKitText("Y ${"%.2f".format(rect.y)}", role = ApkUiTextRole.Note)
                Slider(value = rect.y, onValueChange = { v -> updateMosaic { it.copy(y = v) } }, valueRange = 0f..1f)
                ApkUiKitText("宽 ${"%.2f".format(rect.w)}", role = ApkUiTextRole.Note)
                Slider(value = rect.w, onValueChange = { v -> updateMosaic { it.copy(w = v) } }, valueRange = 0.05f..1f)
                ApkUiKitText("高 ${"%.2f".format(rect.h)}", role = ApkUiTextRole.Note)
                Slider(value = rect.h, onValueChange = { v -> updateMosaic { it.copy(h = v) } }, valueRange = 0.03f..1f)
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val json = recipeToJson(currentSpec("recipe", System.currentTimeMillis()))
                        copyToClipboard(context, json)
                        toast.success("配方已复制到剪贴板")
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("复制配方") }
                OutlinedButton(
                    onClick = {
                        val text = readClipboard(context)
                        val parsed = runCatching { parseRecipe(text) }.getOrNull()
                        if (parsed == null) {
                            toast.error("剪贴板里没有有效配方")
                        } else {
                            pushUndo()
                            applyRecipe(parsed)
                            toast.success("已导入配方")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("粘贴配方") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val json = recipeToJson(currentSpec("recipe", System.currentTimeMillis()))
                    val link = "walletcanvas://recipe?data=" + URLEncoder.encode(json, "UTF-8")
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }
                        context.startActivity(Intent.createChooser(send, "分享配方链接"))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("分享配方链接（walletcanvas://recipe）") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { exportAndShare() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("导出 PNG 到相册并分享") }
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                StyleButton(
                    text = if (busy) "正在应用…" else "保存并应用",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (busy) return@StyleButton
                        busy = true
                        val spec = currentSpec(draftId, System.currentTimeMillis())
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { coordinator.saveAndApply(cardKey, spec, slot) }
                                    .getOrElse { ApplyResult(false, it.message ?: "保存失败") }
                            }
                            busy = false
                            if (result.ok) toast.success(result.message) else toast.error(result.message)
                            onRefresh()
                            onDismiss()
                        }
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showLibrary) {
        LibraryScreen(
            toast = toast,
            onDismiss = { showLibrary = false },
            onPicked = { path ->
                showLibrary = false
                pushUndo()
                photoPath = path
                toast.success("已载入素材库卡面，可继续调整参数")
            },
        )
    }
}

internal fun recipeToJson(spec: DesignSpec): String = JSONObject().apply {
    put("templateId", spec.templateId.takeIf { it != "custom" } ?: "gradient")
    put("brightness", spec.brightness.toDouble())
    put("shade", spec.shade.toDouble())
    put("showCardName", spec.showCardName)
    put("cardName", spec.cardName)
    put("accentFromCard", spec.accentFromCard)
    put("gradientStart", spec.gradientStart); put("gradientEnd", spec.gradientEnd)
    put("gradientAngle", spec.gradientAngle.toDouble())
    put("shine", spec.shine); put("borderColor", spec.borderColor); put("borderWidth", spec.borderWidth.toDouble())
    put("layers", JSONArray().apply {
        spec.layers.forEach { l ->
            put(JSONObject().apply {
                put("name", l.name); put("kind", l.kind); put("text", l.text)
                put("x", l.x.toDouble()); put("y", l.y.toDouble()); put("scale", l.scale.toDouble())
                put("alpha", l.alpha.toDouble()); put("color", l.color); put("size", l.size.toDouble())
                put("bold", l.bold); put("shadow", l.shadow); put("align", l.align)
                put("typeface", l.typeface)
                put("rotation", l.rotation.toDouble()); put("imagePath", l.imagePath)
            })
        }
    })
    put("mosaicRects", JSONArray().apply {
        spec.mosaicRects.forEach { r ->
            put(JSONObject().apply {
                put("x", r.x.toDouble()); put("y", r.y.toDouble())
                put("w", r.w.toDouble()); put("h", r.h.toDouble())
            })
        }
    })
}.toString(2)

/** Parses a recipe JSON (from the clipboard or a walletcanvas://recipe link) into a DesignSpec. */
internal fun parseRecipe(text: String): DesignSpec? = runCatching {
    val o = JSONObject(text)
    val layers = mutableListOf<LayerSpec>()
    o.optJSONArray("layers")?.let { arr ->
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            layers += LayerSpec(
                name = v.optString("name"),
                kind = v.optString("kind", "shape"),
                text = v.optString("text", ""),
                x = v.optDouble("x", 0.0).toFloat(),
                y = v.optDouble("y", 0.0).toFloat(),
                scale = v.optDouble("scale", 1.0).toFloat(),
                alpha = v.optDouble("alpha", 1.0).toFloat(),
                color = v.optInt("color", -1),
                size = v.optDouble("size", 0.06).toFloat(),
                bold = v.optBoolean("bold", true),
                shadow = v.optBoolean("shadow", false),
                align = v.optString("align", "left"),
                typeface = v.optString("typeface", "sans"),
                rotation = v.optDouble("rotation", 0.0).toFloat(),
                imagePath = v.optString("imagePath").ifBlank { null },
            )
        }
    }
    val mosaicRects = mutableListOf<MosaicRect>()
    o.optJSONArray("mosaicRects")?.let { arr ->
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            mosaicRects += MosaicRect(
                x = v.optDouble("x", 0.55).toFloat(),
                y = v.optDouble("y", 0.72).toFloat(),
                w = v.optDouble("w", 0.35).toFloat(),
                h = v.optDouble("h", 0.12).toFloat(),
            )
        }
    }
    DesignSpec(
        id = "recipe",
        name = "recipe",
        templateId = o.optString("templateId", "gradient").takeIf { it in DesignCatalog.ids } ?: "gradient",
        layers = layers,
        brightness = o.optDouble("brightness", 1.0).toFloat().coerceIn(0.5f, 1.5f),
        shade = o.optDouble("shade", 0.0).toFloat().coerceIn(0f, 0.6f),
        showCardName = o.optBoolean("showCardName", true),
        cardName = o.optString("cardName", ""),
        accentFromCard = o.optBoolean("accentFromCard", false),
        gradientStart = o.optInt("gradientStart", 0),
        gradientEnd = o.optInt("gradientEnd", 0),
        gradientAngle = o.optDouble("gradientAngle", 45.0).toFloat(),
        shine = o.optBoolean("shine", false),
        borderColor = o.optInt("borderColor", 0),
        borderWidth = o.optDouble("borderWidth", 0.0).toFloat(),
        mosaicRects = mosaicRects,
    )
}.getOrNull()

private fun lighten(color: Int, amount: Float): Int {
    val r = (android.graphics.Color.red(color) + (255 - android.graphics.Color.red(color)) * amount).toInt()
    val g = (android.graphics.Color.green(color) + (255 - android.graphics.Color.green(color)) * amount).toInt()
    val b = (android.graphics.Color.blue(color) + (255 - android.graphics.Color.blue(color)) * amount).toInt()
    return android.graphics.Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("WalletCanvas recipe", text))
}

private fun readClipboard(context: Context): String {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = manager.primaryClip ?: return ""
    if (clip.itemCount == 0) return ""
    return clip.getItemAt(0).coerceToText(context).toString()
}

private fun downloadToFile(url: String, dest: File): Boolean = runCatching {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 12000
        instanceFollowRedirects = true
    }
    conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
    conn.disconnect()
    dest.length() > 0
}.getOrDefault(false)

/** Averages mid-tone pixels of a downscaled copy; returns opaque ARGB or 0 when undecidable. */
private fun decodeDominantColor(path: String): Int {
    val bitmap = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return 0
    val small = runCatching { Bitmap.createScaledBitmap(bitmap, 24, 24, true) }.getOrNull() ?: bitmap
    var r = 0L; var g = 0L; var b = 0L; var n = 0L
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    for (c in pixels) {
        val a = (c ushr 24) and 0xFF
        if (a < 128) continue
        val pr = (c ushr 16) and 0xFF
        val pg = (c ushr 8) and 0xFF
        val pb = c and 0xFF
        val sum = pr + pg + pb
        if (sum in 90..660) { r += pr; g += pg; b += pb; n++ }
    }
    if (n == 0L) return 0
    val color = android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    if (small !== bitmap) small.recycle()
    bitmap.recycle()
    return color
}

private fun saveToGallery(context: Context, bitmap: Bitmap): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "walletcanvas_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/WalletCanvas")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    context.contentResolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    } ?: return null
    return uri
}
