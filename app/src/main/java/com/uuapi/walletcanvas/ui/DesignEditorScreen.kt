package com.uuapi.walletcanvas.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Design editor: pick a built-in template or import a photo, tune brightness/shade/card name,
 * preview the composed card, then save and apply it to a specific card slot.
 * Design recipes can be copied to / pasted from the clipboard as JSON.
 */
@Composable
fun DesignEditorScreen(
    cardKey: String,
    cardLabel: String,
    slot: String,
    coordinator: ArtworkCoordinator,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var templateId by remember { mutableStateOf("violet") }
    var photoPath by remember { mutableStateOf<String?>(null) }
    var brightness by remember { mutableFloatStateOf(1f) }
    var shade by remember { mutableFloatStateOf(0f) }
    var showName by remember { mutableStateOf(true) }
    var cardName by remember { mutableStateOf(cardLabel.take(24)) }
    var accent by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun currentSpec(id: String, updatedAt: Long): DesignSpec = DesignSpec(
        id = id,
        name = if (cardName.isNotBlank()) cardName else "自定义卡面",
        templateId = if (photoPath != null) "custom" else templateId,
        sourcePath = photoPath,
        brightness = brightness,
        shade = shade,
        showCardName = showName,
        cardName = cardName,
        accentFromCard = accent,
        updatedAt = updatedAt,
    )

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "designs").apply { mkdirs() }
                        val dest = File(dir, "src_${System.currentTimeMillis()}.img")
                        val input = context.contentResolver.openInputStream(uri) ?: error("无法打开图片")
                        input.use { src -> dest.outputStream().use { src.copyTo(it) } }
                        dest.absolutePath
                    }.getOrNull()
                }
                if (copied != null) {
                    photoPath = copied
                    toast.success("照片已导入")
                } else {
                    toast.error("导入照片失败")
                }
            }
        }
    }

    LaunchedEffect(templateId, photoPath, brightness, shade, showName, cardName, accent) {
        val spec = currentSpec("preview", updatedAt = 0L)
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { ArtworkComposer.composeCard(spec, cardKey) }.getOrNull()
        }
        preview = bitmap?.asImageBitmap()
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

            ApkUiKitText("底图", role = ApkUiTextRole.Note)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DesignCatalog.ids.take(3).forEach { id ->
                    OutlinedButton(
                        onClick = { templateId = id; photoPath = null },
                        modifier = Modifier.weight(1f),
                    ) { Text(id.take(5), maxLines = 1) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DesignCatalog.ids.drop(3).forEach { id ->
                    OutlinedButton(
                        onClick = { templateId = id; photoPath = null },
                        modifier = Modifier.weight(1f),
                    ) { Text(id.take(5), maxLines = 1) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch("image/*") },
                    modifier = Modifier.weight(1f),
                ) { Text(if (photoPath == null) "导入照片" else "更换照片") }
                if (photoPath != null) {
                    OutlinedButton(
                        onClick = { photoPath = null },
                        modifier = Modifier.weight(1f),
                    ) { Text("改回模板") }
                }
            }
            Spacer(Modifier.height(4.dp))
            ApkUiKitText(
                if (photoPath != null) "当前底图：本地照片（Lanczos3 缩放）" else "当前底图：内置模板 $templateId",
                role = ApkUiTextRole.Note,
            )
            Spacer(Modifier.height(12.dp))

            ApkUiKitText("亮度 ${"%.2f".format(brightness)}", role = ApkUiTextRole.Note)
            Slider(value = brightness, onValueChange = { brightness = it }, valueRange = 0.5f..1.5f)
            ApkUiKitText("阴影 ${"%.2f".format(shade)}", role = ApkUiTextRole.Note)
            Slider(value = shade, onValueChange = { shade = it }, valueRange = 0f..0.6f)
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
                    ApkUiKitText("相似卡防混淆色标", role = ApkUiTextRole.ActionLabel)
                    ApkUiKitText("按卡片自动生成右上角彩色标记，同银行多卡可区分", role = ApkUiTextRole.Note)
                }
                Switch(checked = accent, onCheckedChange = { accent = it })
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
                        val parsed = runCatching { recipeFromJson(text) }.getOrNull()
                        if (parsed == null) {
                            toast.error("剪贴板里没有有效配方")
                        } else {
                            templateId = parsed.templateId
                            photoPath = null
                            brightness = parsed.brightness
                            shade = parsed.shade
                            showName = parsed.showCardName
                            cardName = parsed.cardName
                            accent = parsed.accentFromCard
                            toast.success("已导入配方")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("粘贴配方") }
            }
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                StyleButton(
                    text = if (busy) "正在应用…" else "保存并应用",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (busy) return@StyleButton
                        busy = true
                        val spec = currentSpec("custom_${System.currentTimeMillis()}", System.currentTimeMillis())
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
}

private fun recipeToJson(spec: DesignSpec): String = JSONObject().apply {
    put("templateId", spec.templateId.takeIf { it != "custom" } ?: "violet")
    put("brightness", spec.brightness.toDouble())
    put("shade", spec.shade.toDouble())
    put("showCardName", spec.showCardName)
    put("cardName", spec.cardName)
    put("accentFromCard", spec.accentFromCard)
}.toString(2)

private fun recipeFromJson(text: String): DesignSpec {
    val o = JSONObject(text)
    return DesignSpec(
        id = "recipe",
        name = "recipe",
        templateId = o.optString("templateId", "violet").takeIf { it in DesignCatalog.ids } ?: "violet",
        brightness = o.optDouble("brightness", 1.0).toFloat().coerceIn(0.5f, 1.5f),
        shade = o.optDouble("shade", 0.0).toFloat().coerceIn(0f, 0.6f),
        showCardName = o.optBoolean("showCardName", true),
        cardName = o.optString("cardName", ""),
        accentFromCard = o.optBoolean("accentFromCard", false),
    )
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
