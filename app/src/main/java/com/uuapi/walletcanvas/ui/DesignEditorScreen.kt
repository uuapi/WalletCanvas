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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.graphics.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.SegmentedTabs
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleChip
import com.uuapi.apkuikit.StyleColorPicker
import com.uuapi.apkuikit.StyleSlider
import com.uuapi.apkuikit.StyleSwitch
import com.uuapi.apkuikit.StyleTextField
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.motionDuration
import com.uuapi.apkuikit.motionEnabled
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.BadgeRegionMath
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.artwork.StickerCatalog
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Target width of the live editor preview frames; export and apply still render full size. */
private const val PREVIEW_WIDTH = 720

private val LAYER_COLOR_PRESETS = listOf(
    -1 to "白", 0xFF111827.toInt() to "黑", 0xFFEF4444.toInt() to "红",
    0xFF3B82F6.toInt() to "蓝", 0xFF22C55E.toInt() to "绿", 0xFFF59E0B.toInt() to "橙",
)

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
    val badgeRegion: MosaicRect?,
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
    // Bumped on every toggle so a download that finishes after another toggle is ignored.
    var originalToken by remember { mutableIntStateOf(0) }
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
    var badgeRegion by remember { mutableStateOf<MosaicRect?>(null) }
    var pickingBadge by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var layerColorPicker by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var undoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }
    var redoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }
    var pendingUndo by remember { mutableStateOf<EditorSnapshot?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(stateStore.favoriteTemplates) }
    var recent by remember { mutableStateOf(stateStore.recentTemplates) }
    // One design id per editor session: pressing "保存并套用" repeatedly updates the same
    // design instead of piling up a new custom_<timestamp> entry on every tap.
    val draftId = remember { "custom_${System.currentTimeMillis()}" }

    // The original card art is only decoded while the badge-region picker is open.
    val badgeFrame by produceState<ImageBitmap?>(initialValue = null, pickingBadge, originalPath) {
        value = if (pickingBadge && originalPath != null) {
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(originalPath) }.getOrNull()?.asImageBitmap()
            }
        } else {
            null
        }
    }

    fun snapshot(): EditorSnapshot = EditorSnapshot(
        templateId, photoPath, brightness, shade, showName, cardName, accent,
        preserveOriginal, originalPath, tintEnabled, tintColor, layers, selectedLayer,
        gradientStart, gradientEnd, gradientAngle, showOriginal, mosaicRects, selectedMosaic,
        photoRotation, photoFlip, shine, borderColor, borderWidth, badgeTopFraction, badgeRegion,
    )

    // State at the start of this editing session; leaving with a different look asks first.
    val baseline = remember { snapshot() }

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
        badgeRegion = s.badgeRegion
    }

    fun pushUndo() {
        // The custom colour wheel has no end callback, so a pending colour step is closed here
        // and kept as its own undo entry before the discrete edit is recorded.
        pendingUndo?.let { undoStack = (undoStack + it).takeLast(20) }
        pendingUndo = null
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
        if (pendingUndo != null) endSlider()
        val prev = undoStack.lastOrNull() ?: return
        redoStack = redoStack + snapshot()
        undoStack = undoStack.dropLast(1)
        restore(prev)
    }

    fun redo() {
        if (pendingUndo != null) endSlider()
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
        badgeRegion = if (preserveOriginal) badgeRegion else null,
        updatedAt = updatedAt,
    )

    fun updateLayer(transform: (LayerSpec) -> LayerSpec) {
        if (selectedLayer !in layers.indices) return
        layers = layers.mapIndexed { index, layer -> if (index == selectedLayer) transform(layer) else layer }
    }

    /** Moves the layer at [from] to [to] in paint order (higher index = closer to the viewer). */
    fun moveLayer(from: Int, to: Int) {
        if (from !in layers.indices || to !in layers.indices || from == to) return
        pushUndo()
        val next = layers.toMutableList()
        val moved = next.removeAt(from)
        next.add(to, moved)
        layers = next
        selectedLayer = to
    }

    fun duplicateLayer(index: Int) {
        if (index !in layers.indices) return
        pushUndo()
        val source = layers[index]
        val base = source.name.ifBlank { source.kind }.take(12)
        layers = layers + source.copy(name = "$base 副本")
        selectedLayer = layers.lastIndex
    }

    fun updateMosaic(transform: (MosaicRect) -> MosaicRect) {
        if (selectedMosaic !in mosaicRects.indices) return
        mosaicRects = mosaicRects.mapIndexed { index, rect -> if (index == selectedMosaic) transform(rect) else rect }
    }

    /** Replaces the whole editor state with [parsed]; nothing from the previous design carries over. */
    fun applyRecipe(parsed: DesignSpec) {
        templateId = parsed.templateId
        photoPath = null
        brightness = parsed.brightness
        shade = parsed.shade
        showName = parsed.showCardName
        cardName = parsed.cardName
        accent = parsed.accentFromCard
        preserveOriginal = false
        originalPath = null
        pickingBadge = false
        tintColor = parsed.tintColor
        tintEnabled = false
        layers = parsed.layers
        selectedLayer = -1
        gradientStart = parsed.gradientStart
        gradientEnd = parsed.gradientEnd
        gradientAngle = parsed.gradientAngle
        showOriginal = false
        mosaicRects = parsed.mosaicRects
        selectedMosaic = -1
        photoRotation = parsed.photoRotation
        photoFlip = parsed.photoFlip
        shine = parsed.shine
        borderColor = parsed.borderColor
        borderWidth = parsed.borderWidth
        badgeTopFraction = parsed.badgeTopFraction
        badgeRegion = parsed.badgeRegion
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
                    pushUndo()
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
        photoRotation, photoFlip, shine, borderColor, borderWidth, badgeTopFraction, badgeRegion,
    ) {
        // A colour-wheel drag or slider sweep changes state many times in quick succession; the
        // short pause cancels the previous pass so only the latest frame gets composited.
        if (pendingUndo != null) delay(120)
        if (showOriginal && originalPath != null) {
            val original = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(originalPath) }.getOrNull()
            }
            preview = original?.asImageBitmap()
        } else {
            val spec = currentSpec("preview", updatedAt = 0L)
            val bitmap = withContext(Dispatchers.IO) {
                // 720px is plenty for the on-screen frame; composing at that width instead of full
                // card resolution keeps slider drags responsive. Export still uses full size.
                runCatching { ArtworkComposer.composeCard(spec, cardKey, targetWidth = PREVIEW_WIDTH) }.getOrNull()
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

    val shortLabel = cardLabel.let { if (it.length > 16) it.take(14) + "…" else it }
    // Only real design changes count as dirty; selecting a layer/mosaic or previewing the original
    // card art is a view state, not an edit.
    val currentState = snapshot().copy(selectedLayer = -1, selectedMosaic = -1, showOriginal = false)
    val baselineState = baseline.copy(selectedLayer = -1, selectedMosaic = -1, showOriginal = false)
    val dirty = currentState != baselineState
    val requestClose = { if (dirty) confirmDiscard = true else onDismiss() }
    // With a layer selected the preview doubles as a direct-manipulation surface.
    val canDragLayer = selectedLayer in layers.indices && !showOriginal
    StyleBottomSheet(title = "编辑卡面 · $shortLabel", onDismissRequest = { requestClose() }) {
        Column(Modifier.fillMaxWidth()) {
            // ---- live preview framed by the brand gradient ----
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(WcBrandBrush).padding(10.dp)) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.586f).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .then(
                            if (canDragLayer) {
                                Modifier.pointerInput(selectedLayer) {
                                    detectDragGestures(
                                        onDragStart = { beginSlider() },
                                        onDragEnd = { endSlider() },
                                        onDragCancel = { endSlider() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            // The composed frame keeps the card aspect ratio, so a
                                            // pixel delta maps straight onto the 0..1 layer anchor.
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            updateLayer { layer ->
                                                layer.copy(
                                                    x = (layer.x + dragAmount.x / w).coerceIn(0f, 1f),
                                                    y = (layer.y + dragAmount.y / h).coerceIn(0f, 1f),
                                                )
                                            }
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // Old and new frames crossfade so dragging a slider reads as a smooth change
                    // instead of a slideshow of previews.
                    Crossfade(
                        targetState = preview,
                        animationSpec = tween(durationMillis = motionDuration(240), easing = FastOutSlowInEasing),
                        label = "editorPreview",
                        modifier = Modifier.fillMaxSize(),
                    ) { frame ->
                        if (frame != null) {
                            Image(
                                bitmap = frame,
                                contentDescription = "卡面预览",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    WcSpinner(size = 26, color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.height(6.dp))
                                    ApkUiKitText("正在生成预览…", role = ApkUiTextRole.Note)
                                }
                            }
                        }
                    }
                    WcPreviewTag(
                        text = when {
                            showOriginal && originalPath != null -> "原图对比"
                            photoPath != null -> "照片底图"
                            else -> "模板 · ${DesignCatalog.label(templateId)}"
                        },
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StyleButton(
                    text = "撤销",
                    icon = R.drawable.ic_ui_back,
                    enabled = undoStack.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    onClick = { undo() },
                )
                StyleButton(
                    text = "重做",
                    icon = R.drawable.ic_ui_refresh,
                    enabled = redoStack.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    onClick = { redo() },
                )
                StyleButton(
                    text = if (templateId in favorites) "已收藏" else "收藏",
                    icon = R.drawable.ic_ui_star,
                    primary = templateId in favorites,
                    modifier = Modifier.weight(1f),
                    onClick = { favorites = stateStore.toggleFavoriteTemplate(templateId) },
                )
            }

            EditorSection("底图模板")
            WcPanel {
                val orderedIds = remember(favorites, recent) {
                    val favs = favorites.filter { it in DesignCatalog.ids }
                    val recents = recent.filter { it in DesignCatalog.ids && it !in favs }
                    (favs + recents + DesignCatalog.ids.filter { it !in favs && it !in recents }).distinct()
                }
                WcTemplateGrid(
                    templateIds = orderedIds,
                    selected = { photoPath == null && templateId == it },
                    badgeOf = { id ->
                        when {
                            id in favorites -> "★ 收藏"
                            id in recent.take(3) -> "最近"
                            else -> null
                        }
                    },
                    onPick = { id ->
                        pushUndo()
                        templateId = id
                        photoPath = null
                        stateStore.markTemplateUsed(id)
                        recent = stateStore.recentTemplates
                    },
                )
                Spacer(Modifier.height(10.dp))
                ApkUiKitText(
                    if (photoPath != null) "当前底图：本地照片"
                    else "当前底图：内置模板 ${DesignCatalog.label(templateId)}",
                    role = ApkUiTextRole.Note,
                )
            }

            if (templateId == "gradient" && photoPath == null) {
                EditorSection("渐变参数")
                WcPanel {
                    ApkUiKitText("起始色", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(4.dp))
                    StyleColorPicker(
                        color = Color(gradientStart),
                        onColorChange = { picked ->
                            val argb = picked.toArgb()
                            if (argb != gradientStart) {
                                beginSlider()
                                gradientStart = argb
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    ApkUiKitText("结束色", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(4.dp))
                    StyleColorPicker(
                        color = Color(gradientEnd),
                        onColorChange = { picked ->
                            val argb = picked.toArgb()
                            if (argb != gradientEnd) {
                                beginSlider()
                                gradientEnd = argb
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    EditorSlider(
                        label = "渐变角度",
                        valueText = "${gradientAngle.toInt()}°",
                        value = gradientAngle,
                        range = 0f..360f,
                        onChange = { gradientAngle = it },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                }
            }
            if (tintColor != 0) {
                Spacer(Modifier.height(10.dp))
                StyleButton(
                    text = "用照片主色一键生成双色渐变",
                    icon = R.drawable.ic_ui_palette,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        pushUndo()
                        gradientStart = tintColor
                        gradientEnd = lighten(tintColor, 0.4f)
                        templateId = "gradient"
                        photoPath = null
                        toast.success("已用照片主色生成渐变模板")
                    },
                )
            }

            EditorSection("照片底图")
            WcPanel {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StyleButton(
                        text = if (photoPath == null) "导入照片" else "更换照片",
                        modifier = Modifier.weight(1f),
                        onClick = { picker.launch("image/*") },
                    )
                    StyleButton(
                        text = "素材库",
                        modifier = Modifier.weight(1f),
                        onClick = { showLibrary = true },
                    )
                    if (photoPath != null) {
                        StyleButton(
                            text = "改回模板",
                            modifier = Modifier.weight(1f),
                            onClick = { if (photoPath != null) { pushUndo(); photoPath = null } },
                        )
                    }
                }
                if (photoPath != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        StyleButton(
                            text = "旋转（$photoRotation°）",
                            modifier = Modifier.weight(1f),
                            onClick = { pushUndo(); photoRotation = (photoRotation + 90) % 360 },
                        )
                        StyleButton(
                            text = if (photoFlip) "已水平翻转" else "水平翻转",
                            modifier = Modifier.weight(1f),
                            onClick = { pushUndo(); photoFlip = !photoFlip },
                        )
                    }
                }
            }

            EditorSection("明暗与卡名")
            WcPanel {
                EditorSlider(
                    label = "亮度",
                    valueText = "%.2f".format(brightness),
                    value = brightness,
                    range = 0.5f..1.5f,
                    onChange = { brightness = it },
                    onBegin = { beginSlider() },
                    onFinish = { endSlider() },
                )
                EditorSlider(
                    label = "阴影",
                    valueText = "%.2f".format(shade),
                    value = shade,
                    range = 0f..0.6f,
                    onChange = { shade = it },
                    onBegin = { beginSlider() },
                    onFinish = { endSlider() },
                )
                Spacer(Modifier.height(4.dp))
                EditorSwitchRow(
                    title = "显示卡名",
                    summary = "在卡面左下角叠加文字",
                    checked = showName,
                    onChange = { if (showName != it) { pushUndo(); showName = it } },
                )
                if (showName) {
                    Spacer(Modifier.height(6.dp))
                    StyleTextField(
                        value = cardName,
                        onValueChange = { next ->
                            val value = next.take(24)
                            if (value != cardName) {
                                beginSlider()
                                cardName = value
                            }
                        },
                        label = "卡名文字",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            EditorSection("原卡徽标与圆角")
            WcPanel {
                EditorSwitchRow(
                    title = "保留原卡徽标与圆角",
                    summary = "下载原卡面，保留徽标区域（可按比例或手动框选）并作为圆角遮罩",
                    checked = preserveOriginal,
                    onChange = { enabled ->
                        originalToken++
                        if (!enabled) {
                            if (preserveOriginal) pushUndo()
                            preserveOriginal = false
                            pickingBadge = false
                        } else if (originalPath != null && isDecodableImage(originalPath!!)) {
                            // Already fetched in this session: reuse it instead of downloading again.
                            pushUndo()
                            preserveOriginal = true
                        } else {
                            val token = originalToken
                            // The snapshot before the optimistic switch, committed once the file is in.
                            val before = snapshot()
                            preserveOriginal = true
                            scope.launch {
                                val path = withContext(Dispatchers.IO) {
                                    val dir = File(context.filesDir, "originals").apply { mkdirs() }
                                    val dest = File(dir, "$cardKey.img")
                                    if (downloadToFile(artUrl, dest)) dest.absolutePath else null
                                }
                                // Another toggle happened while downloading: its state wins.
                                if (token != originalToken) return@launch
                                if (path != null) {
                                    pendingUndo?.let { undoStack = (undoStack + it).takeLast(20) }
                                    pendingUndo = null
                                    undoStack = (undoStack + before).takeLast(20)
                                    redoStack = emptyList()
                                    originalPath = path
                                    toast.success("已下载原卡面")
                                } else {
                                    preserveOriginal = false
                                    toast.error("下载原卡面失败：请检查网络，或该卡面地址已失效")
                                }
                            }
                        }
                    },
                )
                if (preserveOriginal && originalPath != null) {
                    Spacer(Modifier.height(6.dp))
                    if (badgeRegion == null) {
                        // No manual region yet: keep the classic full-width top band with its slider.
                        EditorSlider(
                            label = "徽标保留比例",
                            valueText = "${(badgeTopFraction * 100).toInt()}%",
                            value = badgeTopFraction,
                            range = 0.08f..0.5f,
                            onChange = { badgeTopFraction = it },
                            onBegin = { beginSlider() },
                            onFinish = { endSlider() },
                        )
                    } else {
                        val region = badgeRegion ?: BadgeRegionMath.topBand(badgeTopFraction)
                        ApkUiKitText(
                            "已手动框选徽标区域：横向保留 ${(region.w * 100).toInt()}%，纵向保留 ${(region.h * 100).toInt()}%",
                            role = ApkUiTextRole.Note,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        StyleButton(
                            text = when {
                                pickingBadge -> "完成框选"
                                badgeRegion == null -> "手动框选徽标区域"
                                else -> "调整框选区域"
                            },
                            primary = pickingBadge,
                            modifier = Modifier.weight(1f),
                            onClick = { pickingBadge = !pickingBadge },
                        )
                        if (badgeRegion != null) {
                            StyleButton(
                                text = "恢复顶部通栏",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    pushUndo()
                                    badgeRegion = null
                                    pickingBadge = false
                                },
                            )
                        }
                    }
                    if (pickingBadge) {
                        Spacer(Modifier.height(8.dp))
                        val frame = badgeFrame
                        if (frame != null) {
                            BadgeRegionPicker(
                                image = frame,
                                region = badgeRegion ?: BadgeRegionMath.topBand(badgeTopFraction),
                                onRegionChange = { badgeRegion = it },
                                onGestureStart = { beginSlider() },
                                onGestureEnd = { endSlider() },
                            )
                        } else {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1.586f),
                                contentAlignment = Alignment.Center,
                            ) {
                                WcSpinner(size = 22, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText(
                            "在原卡面上拖动框选要保留的徽标区域：框内拖动可移动，拖动四角可缩放，框外拖动可重新框选。",
                            role = ApkUiTextRole.Note,
                        )
                    }
                }
                if (originalPath != null) {
                    Spacer(Modifier.height(4.dp))
                    EditorSwitchRow(
                        title = "预览原图",
                        summary = "切换查看下载的原卡面，便于对比徽标与圆角",
                        checked = showOriginal,
                        onChange = { showOriginal = it },
                    )
                }
            }

            EditorSection("色彩与质感")
            WcPanel {
                if (tintColor != 0) {
                    EditorSwitchRow(
                        title = "叠加照片主色",
                        summary = "提取的主色 #%06X".format(tintColor and 0xFFFFFF),
                        checked = tintEnabled,
                        onChange = { if (tintEnabled != it) { pushUndo(); tintEnabled = it } },
                    )
                }
                EditorSwitchRow(
                    title = "相似卡防混淆色标",
                    summary = "按卡片自动生成右上角彩色标记，同银行多卡可区分",
                    checked = accent,
                    onChange = { if (accent != it) { pushUndo(); accent = it } },
                )
                EditorSwitchRow(
                    title = "卡面光泽",
                    summary = "叠加斜向高光带",
                    checked = shine,
                    onChange = { if (shine != it) { pushUndo(); shine = it } },
                )
                EditorSwitchRow(
                    title = "卡面描边",
                    summary = "沿圆角边缘绘制描边",
                    checked = borderColor != 0,
                    onChange = { enabled ->
                        if ((borderColor != 0) != enabled) {
                            pushUndo()
                            borderColor = if (enabled) -1 else 0
                        }
                    },
                )
                if (borderColor != 0) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            -1 to "白", 0xFF111827.toInt() to "黑", 0xFFF59E0B.toInt() to "金",
                            0xFF3B82F6.toInt() to "蓝", 0xFFEC4899.toInt() to "粉",
                        ).forEach { (color, label) ->
                            StyleChip(text = label, selected = borderColor == color, onClick = {
                                if (borderColor != color) {
                                    pushUndo()
                                    borderColor = color
                                }
                            })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    EditorSlider(
                        label = "描边宽度",
                        valueText = "%.3f".format(borderWidth),
                        value = borderWidth,
                        range = 0.004f..0.03f,
                        onChange = { borderWidth = it },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                }
            }

            EditorSection("图层（${layers.size}）")
            WcPanel {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    StyleButton(
                        text = "文字",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            pushUndo()
                            layers = layers + LayerSpec(name = "文字", kind = "text", text = "TEXT", x = 0.07f, y = 0.2f, size = 0.07f, color = -1)
                            selectedLayer = layers.lastIndex
                        },
                    )
                    StyleButton(
                        text = "色块",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            pushUndo()
                            layers = layers + LayerSpec(name = "色块", kind = "shape", x = 0.1f, y = 0.75f, color = -1)
                            selectedLayer = layers.lastIndex
                        },
                    )
                    StyleButton(
                        text = "圆点",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            pushUndo()
                            layers = layers + LayerSpec(name = "圆点", kind = "dot", x = 0.86f, y = 0.8f, color = -1)
                            selectedLayer = layers.lastIndex
                        },
                    )
                    StyleButton(
                        text = "贴纸",
                        modifier = Modifier.weight(1f),
                        onClick = { stickerPicker.launch("image/*") },
                    )
                }
                Spacer(Modifier.height(6.dp))
                StyleButton(
                    text = if (showStickers) "收起内置贴纸" else "内置贴纸（${StickerCatalog.all.size} 款）",
                    icon = R.drawable.ic_ui_star,
                    primary = showStickers,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showStickers = !showStickers },
                )
                if (showStickers) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        StickerCatalog.all.forEach { sticker ->
                            StickerTile(
                                sticker = sticker,
                                onClick = {
                                    pushUndo()
                                    layers = layers + LayerSpec(
                                        name = "贴纸",
                                        kind = "sticker",
                                        text = sticker.id,
                                        x = 0.08f,
                                        y = 0.12f,
                                        scale = 1f,
                                    )
                                    selectedLayer = layers.lastIndex
                                    toast.success("已添加内置贴纸「${sticker.label}」")
                                },
                            )
                        }
                    }
                }
                if (layers.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ApkUiKitText("还没有图层；点上面的按钮添加文字、色块、圆点、贴纸或内置贴纸", role = ApkUiTextRole.Note)
                }
                // Topmost layer first, matching the stacking order on the card: later entries are
                // drawn on top, so "上移" moves a layer one step towards the top of this list.
                layers.indices.reversed().forEach { index ->
                    val layer = layers[index]
                    Spacer(Modifier.height(8.dp))
                    val layerTag = if (layer.kind == "sticker") StickerCatalog.label(layer.text) else layer.text.take(8)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        StyleChip(
                            text = (if (selectedLayer == index) "● " else "○ ") +
                                "${layer.name.ifBlank { layer.kind }} $layerTag",
                            selected = selectedLayer == index,
                            onClick = {
                                if (selectedLayer != index && layerColorPicker) {
                                    endSlider()
                                    layerColorPicker = false
                                }
                                selectedLayer = index
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        StyleButton(
                            text = "删除",
                            icon = R.drawable.ic_ui_delete,
                            onClick = {
                                if (layerColorPicker) {
                                    endSlider()
                                    layerColorPicker = false
                                }
                                pushUndo()
                                layers = layers.filterIndexed { i, _ -> i != index }
                                if (selectedLayer == index) selectedLayer = -1
                                else if (selectedLayer > index) selectedLayer--
                            },
                        )
                    }
                    if (selectedLayer == index) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StyleButton(
                                text = "上移",
                                enabled = index < layers.lastIndex,
                                modifier = Modifier.weight(1f),
                                onClick = { moveLayer(index, index + 1) },
                            )
                            StyleButton(
                                text = "下移",
                                enabled = index > 0,
                                modifier = Modifier.weight(1f),
                                onClick = { moveLayer(index, index - 1) },
                            )
                            StyleButton(
                                text = "复制",
                                icon = R.drawable.ic_ui_copy,
                                modifier = Modifier.weight(1f),
                                onClick = { duplicateLayer(index) },
                            )
                        }
                    }
                }
            }
            if (selectedLayer in layers.indices) {
                val layer = layers[selectedLayer]
                Spacer(Modifier.height(8.dp))
                WcPanel {
                    ApkUiKitText("在预览图上直接拖动可移动这个图层，也可以用下面的滑杆微调", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(4.dp))
                    EditorSlider(
                        label = "横向位置",
                        valueText = "%.2f".format(layer.x),
                        value = layer.x,
                        range = 0f..1f,
                        onChange = { v -> updateLayer { it.copy(x = v) } },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                    EditorSlider(
                        label = "纵向位置",
                        valueText = "%.2f".format(layer.y),
                        value = layer.y,
                        range = 0f..1f,
                        onChange = { v -> updateLayer { it.copy(y = v) } },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                    EditorSlider(
                        label = "缩放",
                        valueText = "%.2f".format(layer.scale),
                        value = layer.scale,
                        range = 0.3f..3f,
                        onChange = { v -> updateLayer { it.copy(scale = v) } },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                    EditorSlider(
                        label = "不透明度",
                        valueText = "%.2f".format(layer.alpha),
                        value = layer.alpha,
                        range = 0f..1f,
                        onChange = { v -> updateLayer { it.copy(alpha = v) } },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                    EditorSlider(
                        label = "旋转",
                        valueText = "${layer.rotation.toInt()}°",
                        value = layer.rotation,
                        range = 0f..360f,
                        onChange = { v -> updateLayer { it.copy(rotation = v) } },
                        onBegin = { beginSlider() },
                        onFinish = { endSlider() },
                    )
                    if (layer.kind == "image") {
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText("贴纸图层：用上面的位置 / 缩放 / 旋转 / 不透明度调整位置与大小", role = ApkUiTextRole.Note)
                    }
                    if (layer.kind == "sticker") {
                        Spacer(Modifier.height(4.dp))
                        ApkUiKitText(
                            "内置贴纸「${StickerCatalog.label(layer.text)}」：矢量绘制，放大不糊；下方可直接换款，位置与大小保持不变",
                            role = ApkUiTextRole.Note,
                        )
                        Spacer(Modifier.height(8.dp))
                        ApkUiKitText("更换贴纸", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(2.dp))
                        val currentSticker = layer.text.trim().lowercase()
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            StickerCatalog.all.forEach { sticker ->
                                StickerTile(
                                    sticker = sticker,
                                    selected = sticker.id == currentSticker,
                                    onClick = {
                                        if (sticker.id != currentSticker) {
                                            // One undo step per swap; keep position, scale, rotation and alpha as they are.
                                            pushUndo()
                                            updateLayer { it.copy(text = sticker.id) }
                                            toast.success("已换成「${sticker.label}」")
                                        }
                                    },
                                )
                            }
                        }
                    }
                    if (layer.kind == "text") {
                        Spacer(Modifier.height(8.dp))
                        StyleTextField(
                            value = layer.text,
                            onValueChange = { v -> updateLayer { it.copy(text = v.take(24)) } },
                            label = "图层文字",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        EditorSlider(
                            label = "字号",
                            valueText = "%.2f".format(layer.size),
                            value = layer.size,
                            range = 0.03f..0.15f,
                            onChange = { v -> updateLayer { it.copy(size = v) } },
                            onBegin = { beginSlider() },
                            onFinish = { endSlider() },
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ApkUiKitText("粗体", role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
                            StyleSwitch(checked = layer.bold, onCheckedChange = { v -> if (layer.bold != v) { pushUndo(); updateLayer { it.copy(bold = v) } } })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ApkUiKitText("文字阴影", role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
                            StyleSwitch(checked = layer.shadow, onCheckedChange = { v -> if (layer.shadow != v) { pushUndo(); updateLayer { it.copy(shadow = v) } } })
                        }
                        Spacer(Modifier.height(8.dp))
                        ApkUiKitText("对齐", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(4.dp))
                        val aligns = listOf("left" to "左对齐", "center" to "居中", "right" to "右对齐")
                        SegmentedTabs(
                            options = aligns.map { it.second },
                            selectedIndex = aligns.indexOfFirst { it.first == layer.align }.coerceAtLeast(0),
                            onSelect = { idx ->
                                val next = aligns[idx].first
                                if (layer.align != next) { pushUndo(); updateLayer { it.copy(align = next) } }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        ApkUiKitText("字体", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(4.dp))
                        val fonts = listOf("sans" to "无衬线", "serif" to "衬线", "monospace" to "等宽", "cursive" to "手写")
                        SegmentedTabs(
                            options = fonts.map { it.second },
                            selectedIndex = fonts.indexOfFirst { it.first == layer.typeface }.coerceAtLeast(0),
                            onSelect = { idx ->
                                val next = fonts[idx].first
                                if (layer.typeface != next) { pushUndo(); updateLayer { it.copy(typeface = next) } }
                            },
                        )
                    }
                    // Built-in stickers carry their own palette, so the tint chips are hidden for them.
                    if (layer.kind != "sticker") {
                        Spacer(Modifier.height(10.dp))
                        ApkUiKitText("图层颜色", role = ApkUiTextRole.Note)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LAYER_COLOR_PRESETS.forEach { (color, label) ->
                                StyleChip(text = label, selected = layer.color == color && !layerColorPicker, onClick = {
                                    if (layer.color != color) {
                                        pushUndo()
                                        updateLayer { it.copy(color = color) }
                                    }
                                    if (layerColorPicker) {
                                        endSlider()
                                        layerColorPicker = false
                                    }
                                })
                            }
                            StyleChip(
                                text = "自定义",
                                selected = layerColorPicker || LAYER_COLOR_PRESETS.none { it.first == layer.color },
                                onClick = {
                                    if (layerColorPicker) {
                                        endSlider()
                                        layerColorPicker = false
                                    } else {
                                        layerColorPicker = true
                                    }
                                },
                            )
                        }
                        if (layerColorPicker) {
                            Spacer(Modifier.height(8.dp))
                            StyleColorPicker(
                                color = Color(layer.color),
                                onColorChange = { picked ->
                                    val argb = picked.toArgb()
                                    // Read the live state: the lambda outlives this composition.
                                    if (layers.getOrNull(selectedLayer)?.color != argb) {
                                        // One undo step for the whole colour adjustment; the step is
                                        // committed when the picker closes or another edit starts.
                                        beginSlider()
                                        updateLayer { it.copy(color = argb) }
                                    }
                                },
                            )
                            Spacer(Modifier.height(4.dp))
                            ApkUiKitText("拖动色盘选择任意颜色，点「自定义」收起；收起后本次调色记为一步撤销", role = ApkUiTextRole.Note)
                        }
                    }
                }
            }

            EditorSection("打码区域（${mosaicRects.size}）")
            WcPanel {
                StyleButton(
                    text = "添加打码区域（底图马赛克）",
                    icon = R.drawable.ic_ui_lock,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        pushUndo()
                        mosaicRects = mosaicRects + MosaicRect()
                        selectedMosaic = mosaicRects.lastIndex
                    },
                )
                if (mosaicRects.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ApkUiKitText("还没有打码区域；适合遮住卡号、姓名等敏感信息", role = ApkUiTextRole.Note)
                }
                mosaicRects.forEachIndexed { index, rect ->
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        StyleChip(
                            text = (if (selectedMosaic == index) "● " else "○ ") +
                                "区域 ${index + 1} · ${"%.2f".format(rect.x)},${"%.2f".format(rect.y)}",
                            selected = selectedMosaic == index,
                            onClick = { selectedMosaic = index },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        StyleButton(
                            text = "删除",
                            icon = R.drawable.ic_ui_delete,
                            onClick = {
                                pushUndo()
                                mosaicRects = mosaicRects.filterIndexed { i, _ -> i != index }
                                if (selectedMosaic == index) selectedMosaic = -1
                                else if (selectedMosaic > index) selectedMosaic--
                            },
                        )
                    }
                }
            }
            if (selectedMosaic in mosaicRects.indices) {
                val rect = mosaicRects[selectedMosaic]
                Spacer(Modifier.height(8.dp))
                WcPanel {
                    EditorSlider(label = "横向位置", valueText = "%.2f".format(rect.x), value = rect.x, range = 0f..1f, onChange = { v -> updateMosaic { it.copy(x = v) } }, onBegin = { beginSlider() }, onFinish = { endSlider() })
                    EditorSlider(label = "纵向位置", valueText = "%.2f".format(rect.y), value = rect.y, range = 0f..1f, onChange = { v -> updateMosaic { it.copy(y = v) } }, onBegin = { beginSlider() }, onFinish = { endSlider() })
                    EditorSlider(label = "宽度", valueText = "%.2f".format(rect.w), value = rect.w, range = 0.05f..1f, onChange = { v -> updateMosaic { it.copy(w = v) } }, onBegin = { beginSlider() }, onFinish = { endSlider() })
                    EditorSlider(label = "高度", valueText = "%.2f".format(rect.h), value = rect.h, range = 0.03f..1f, onChange = { v -> updateMosaic { it.copy(h = v) } }, onBegin = { beginSlider() }, onFinish = { endSlider() })
                }
            }

            EditorSection("配方与导出")
            WcPanel {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StyleButton(
                        text = "复制配方",
                        icon = R.drawable.ic_ui_copy,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val json = recipeToJson(currentSpec("recipe", System.currentTimeMillis()))
                            copyToClipboard(context, json)
                            toast.success("配方已复制到剪贴板")
                        },
                    )
                    StyleButton(
                        text = "粘贴配方",
                        icon = R.drawable.ic_ui_download,
                        modifier = Modifier.weight(1f),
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
                    )
                }
                Spacer(Modifier.height(8.dp))
                StyleButton(
                    text = "分享配方链接",
                    icon = R.drawable.ic_ui_share,
                    modifier = Modifier.fillMaxWidth(),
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
                )
                Spacer(Modifier.height(8.dp))
                StyleButton(
                    text = "导出 PNG 到相册并分享",
                    icon = R.drawable.ic_ui_download,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { exportAndShare() },
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StyleButton(onClick = { requestClose() }, text = "取消", modifier = Modifier.weight(1f))
                StyleButton(
                    text = if (busy) "正在套用…" else "保存并套用",
                    icon = R.drawable.ic_ui_check,
                    primary = true,
                    loading = busy,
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

    if (confirmDiscard) {
        ConfirmDialog(
            visible = true,
            title = "放弃当前修改？",
            message = "退出后本次编辑的调整不会保存；已经套用到卡片上的卡面不受影响。",
            confirmLabel = "放弃修改",
            dismissLabel = "继续编辑",
            destructive = true,
            onConfirm = {
                confirmDiscard = false
                onDismiss()
            },
            onDismiss = { confirmDiscard = false },
        )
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

@Composable
private fun EditorSection(title: String) {
    ApkUiKitText(
        title,
        role = ApkUiTextRole.ActionLabel,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
    )
}

/** Labelled slider that folds its drag into one undo step via [onBegin] / [onFinish]. */
@Composable
private fun EditorSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onBegin: (() -> Unit)? = null,
    onFinish: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ApkUiKitText(label, role = ApkUiTextRole.Note, modifier = Modifier.weight(1f))
            ApkUiKitText(valueText, role = ApkUiTextRole.Note)
        }
        StyleSlider(
            value = value,
            onValueChange = { onBegin?.invoke(); onChange(it) },
            modifier = Modifier.fillMaxWidth(),
            valueRange = range,
            onValueChangeFinished = onFinish,
        )
    }
}

@Composable
private fun EditorSwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            ApkUiKitText(title, role = ApkUiTextRole.ActionLabel)
            ApkUiKitText(summary, role = ApkUiTextRole.Note)
        }
        Spacer(Modifier.width(10.dp))
        StyleSwitch(checked = checked, onCheckedChange = onChange)
    }
}


/**
 * One built-in sticker tile: the vector preview is rendered once, the tile springs down on press
 * and snaps when motion is reduced. [selected] marks the sticker already used by the layer being
 * edited.
 */
@Composable
private fun StickerTile(sticker: StickerCatalog.Sticker, selected: Boolean = false, onClick: () -> Unit) {
    val motion = motionEnabled()
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && motion) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "stickerPress",
    )
    val shape = RoundedCornerShape(12.dp)
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
        animationSpec = tween(durationMillis = motionDuration(180)),
        label = "stickerContainer",
    )
    val ring by animateColorAsState(
        targetValue = if (selected) scheme.primary else Color.Transparent,
        animationSpec = tween(durationMillis = motionDuration(180)),
        label = "stickerRing",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.onSurface,
        animationSpec = tween(durationMillis = motionDuration(180)),
        label = "stickerLabel",
    )
    val preview = remember(sticker.id) {
        runCatching { StickerCatalog.render(sticker.id, 96).asImageBitmap() }.getOrNull()
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            Modifier.size(40.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.clip(shape)
                .background(container)
                .border(1.5.dp, ring, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = "内置贴纸 ${sticker.label}",
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        ApkUiKitText(sticker.label, role = ApkUiTextRole.Note, maxLines = 1, color = labelColor)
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

/**
 * Downloads [url] into [dest] through a sibling temp file and only renames it into place once the
 * whole body arrived, so an interrupted transfer never leaves a half-written original behind.
 */
private fun downloadToFile(url: String, dest: File): Boolean = runCatching {
    val tmp = File(dest.parentFile, dest.name + ".tmp")
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 12000
        instanceFollowRedirects = true
    }
    val copied = runCatching {
        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
    }.isSuccess
    conn.disconnect()
    if (!copied || tmp.length() <= 0L) {
        tmp.delete()
        return@runCatching false
    }
    if (tmp.renameTo(dest)) return@runCatching true
    // Rename over an existing file can fail on some storage backends: replace it explicitly.
    dest.delete()
    if (tmp.renameTo(dest)) return@runCatching true
    tmp.delete()
    false
}.getOrDefault(false)

/** True when [path] is a file the bitmap decoder recognises (used to reuse an earlier download). */
private fun isDecodableImage(path: String): Boolean = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    bounds.outWidth > 0 && bounds.outHeight > 0
}.getOrDefault(false)

/** Averages mid-tone pixels of a downscaled copy; returns opaque ARGB or 0 when undecidable. */
private fun decodeDominantColor(path: String): Int {
    // Read the dimensions first and subsample while both sides stay at or above 48px: a full
    // camera photo would otherwise be decoded at sensor resolution just to be shrunk to 24px.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(path, bounds) }
    var sample = 1
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        while (bounds.outWidth / (sample * 2) >= 48 && bounds.outHeight / (sample * 2) >= 48) {
            sample *= 2
        }
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull() ?: return 0
    val small = runCatching { bitmap.scale(24, 24) }.getOrNull() ?: bitmap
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
    val color = if (n == 0L) {
        0
    } else {
        android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }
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
