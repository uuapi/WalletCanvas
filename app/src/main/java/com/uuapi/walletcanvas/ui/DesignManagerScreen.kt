package com.uuapi.walletcanvas.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Design asset manager: list saved designs with usage counts, rename, delete, and export /
 * import a portable design pack (multiple designs in one JSON file).
 */
@Composable
fun DesignManagerScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val configState by rememberLoaded(Unit) { bridge.readConfig() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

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

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runAction {
                val json = coordinator.exportDesignPack()
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    true
                }.getOrDefault(false)
                ApplyResult(ok, if (ok) "设计包已导出" else "导出失败")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runAction {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (text == null) ApplyResult(false, "读取文件失败")
                else coordinator.importDesignPack(text)
            }
        }
    }

    StyleBottomSheet(title = "设计管理", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { exportLauncher.launch("walletcanvas-designs.json") },
                    modifier = Modifier.weight(1f),
                ) { Text("导出设计包") }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.weight(1f),
                ) { Text("导入设计包") }
            }
            Spacer(Modifier.height(8.dp))
            ApkUiKitText("设计包只包含设计参数（JSON），不含照片与下载的原卡图；导入时同名 id 会自动加后缀。", role = ApkUiTextRole.Note)
            Spacer(Modifier.height(12.dp))

            val config = configState
            if (config == null) {
                ApkUiKitText("正在读取设计列表…", role = ApkUiTextRole.Note)
            } else if (config.designs.isEmpty()) {
                ApkUiKitText("还没有保存过设计", role = ApkUiTextRole.Note)
            } else {
                ApkUiKitText("已保存设计（${config.designs.size}）", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(6.dp))
                config.designs.values.sortedByDescending { it.updatedAt }.forEach { spec ->
                    val usage = config.cards.values.count { card ->
                        card.listDesignId == spec.id || card.tapDesignId == spec.id || spec.id in card.rotateDesignIds
                    }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(spec.name.ifBlank { spec.id }, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${spec.id} · ${spec.templateId} · 被 $usage 张卡引用",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(onClick = {
                                renameId = if (renameId == spec.id) null else spec.id
                                renameText = spec.name
                            }) { Text(if (renameId == spec.id) "收起" else "重命名") }
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(onClick = { runAction { coordinator.deleteDesign(spec.id) } }) { Text("删除") }
                        }
                        if (renameId == spec.id) {
                            Spacer(Modifier.height(4.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it.take(24) },
                                    label = { Text("新名称") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(onClick = {
                                    val target = spec.id
                                    val name = renameText
                                    renameId = null
                                    runAction { coordinator.renameDesign(target, name) }
                                }) { Text("保存") }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
