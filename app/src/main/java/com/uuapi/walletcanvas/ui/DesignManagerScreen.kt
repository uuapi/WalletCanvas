package com.uuapi.walletcanvas.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleSearchField
import com.uuapi.apkuikit.StyleTextField
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DesignManagerData(val config: BridgeConfig, val configHealthy: Boolean)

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
    var reload by remember { mutableIntStateOf(0) }
    val configState by rememberLoaded(reload) {
        bridge.readUiSnapshot(includeSeen = false).let { DesignManagerData(it.config, it.configHealthy) }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<DesignSpec?>(null) }

    fun runAction(block: () -> ApplyResult) {
        if (busy) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching(block).getOrElse { ApplyResult(false, it.message ?: "操作失败") }
            }
            busy = false
            if (result.ok) toast.success(result.message) else toast.error(result.message)
            // The sheet keeps its own copy of the design list, so reload it after every action.
            reload++
            onRefresh()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runAction {
                val json = coordinator.exportDesignPack()
                if (json.isEmpty()) return@runAction ApplyResult(false, "读取配置失败，未导出任何内容")
                val ok = runCatching {
                    val stream = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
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

    val data = configState
    val configFailed = data != null && !data.configHealthy
    val config = data?.takeIf { it.configHealthy }?.config
    StyleBottomSheet(title = "设计管理", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            WcHero(
                eyebrow = if (configFailed) "读取失败" else "设计资产",
                headline = when {
                    configFailed -> "读取设计列表失败"
                    config == null -> "正在读取设计库…"
                    else -> "共 ${config.designs.size} 个已保存设计"
                },
                message = if (configFailed) "暂时读不到已保存的设计，请检查 root 权限后重试；已有配置没有被改动"
                else "设计包只包含设计参数，不含照片与原卡面；导入时重名设计会自动加后缀。",
                level = if (configFailed) com.uuapi.apkuikit.theme.StatusLevel.WARN
                else com.uuapi.apkuikit.theme.StatusLevel.INFO,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StyleButton(
                    text = "导出设计包",
                    icon = R.drawable.ic_ui_download,
                    enabled = config != null,
                    onClick = { exportLauncher.launch("walletcanvas-designs.json") },
                    modifier = Modifier.weight(1f),
                )
                StyleButton(
                    text = "导入设计包",
                    icon = R.drawable.ic_ui_add,
                    enabled = config != null,
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (config != null && config.designs.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                StyleSearchField(
                    query = query,
                    onQueryChange = { query = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "搜索设计名称或模板",
                )
            }
            Spacer(Modifier.height(14.dp))

            if (configFailed) {
                WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("读取设计列表失败", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText(
                            "暂时读不到已保存的设计；已有配置没有被改动，请检查 root 权限后重试",
                            role = ApkUiTextRole.Note,
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleButton(
                            text = "重新读取",
                            icon = R.drawable.ic_ui_refresh,
                            onClick = { reload++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else if (config == null) {
                ApkUiKitText("正在读取设计列表…", role = ApkUiTextRole.Note)
            } else if (config.designs.isEmpty()) {
                WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("还没有保存过设计", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("在「卡片」页打开任意卡片 →「自定义设计」保存后会出现在这里", role = ApkUiTextRole.Note)
                    }
                }
            } else {
                val q = query.trim().lowercase()
                val allDesigns = config.designs.values.sortedByDescending { it.updatedAt }
                // Match the saved name, its template label and the internal id so older unnamed
                // designs can still be found.
                val visibleDesigns = if (q.isEmpty()) allDesigns else allDesigns.filter { spec ->
                    spec.name.lowercase().contains(q) ||
                        spec.id.lowercase().contains(q) ||
                        (spec.templateId.takeIf { it.isNotBlank() }?.let { DesignCatalog.label(it) }
                            ?.lowercase()?.contains(q) == true)
                }
                if (visibleDesigns.isEmpty()) {
                    WcPanel {
                        Column(Modifier.fillMaxWidth()) {
                            ApkUiKitText("没有找到匹配的设计", role = ApkUiTextRole.ActionLabel)
                            Spacer(Modifier.height(2.dp))
                            ApkUiKitText("试试其他名称或模板关键词", role = ApkUiTextRole.Note)
                            Spacer(Modifier.height(10.dp))
                            StyleButton(
                                text = "清除搜索",
                                icon = R.drawable.ic_ui_close,
                                onClick = { query = "" },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                visibleDesigns.forEach { spec ->
                    val usage = config.cards.values.count { card ->
                        card.listDesignId == spec.id || card.tapDesignId == spec.id || spec.id in card.rotateDesignIds
                    }
                    val builtinLabel = spec.templateId.takeIf { it.isNotBlank() }?.let { DesignCatalog.label(it) }
                    WcPanel(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(14.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                WcCardArt(
                                    spec = spec,
                                    cardKey = "design|${spec.id}",
                                    modifier = Modifier.width(84.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    ApkUiKitText(
                                        spec.name.ifBlank { spec.id },
                                        role = ApkUiTextRole.ActionLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    ApkUiKitText(
                                        (if (builtinLabel != null) "模板 $builtinLabel · " else "") + "已被 $usage 张卡套用",
                                        role = ApkUiTextRole.Note,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StyleButton(
                                            text = if (renameId == spec.id) "收起" else "重命名",
                                            onClick = {
                                                renameId = if (renameId == spec.id) null else spec.id
                                                renameText = spec.name
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        StyleButton(
                                            text = "删除",
                                            icon = R.drawable.ic_ui_delete,
                                            onClick = {
                                                if (renameId == spec.id) renameId = null
                                                pendingDelete = spec
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            if (renameId == spec.id) {
                                Spacer(Modifier.height(10.dp))
                                StyleTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it.take(24) },
                                    label = "新名称",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                StyleButton(
                                    text = "保存名称",
                                    icon = R.drawable.ic_ui_check,
                                    primary = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        val target = spec.id
                                        val name = renameText
                                        renameId = null
                                        runAction { coordinator.renameDesign(target, name) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pendingDelete?.let { target ->
        val usage = config?.cards?.values?.count { card ->
            card.listDesignId == target.id || card.tapDesignId == target.id || target.id in card.rotateDesignIds
        } ?: 0
        ConfirmDialog(
            visible = true,
            title = "删除设计「${target.name.ifBlank { target.id }}」？",
            message = if (usage > 0) {
                "该设计已被 $usage 张卡套用，删除后会从这些卡片上移除（恢复原卡面）；此操作不可撤销。"
            } else {
                "删除后无法恢复；此操作不可撤销。"
            },
            confirmLabel = "删除",
            dismissLabel = "取消",
            destructive = true,
            onConfirm = {
                pendingDelete = null
                runAction { coordinator.deleteDesign(target.id) }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
