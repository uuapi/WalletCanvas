package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.StyleSwitch
import com.uuapi.apkuikit.StyleTextField
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hook site management: automatic detection (structural probe of the installed Wallet build,
 *  no hand-written obfuscated names) with the M0 manual editor kept as a fallback. */
@Composable
fun HookSignatureScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val loaded by rememberLoaded(Unit) {
        val config = bridge.readConfig()
        Triple(config.hookSignatures, config.autoImageLoaderHook, bridge.readStatus().autoSites)
    }
    var drafts by remember { mutableStateOf<List<HookSignatureSpec>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var className by remember { mutableStateOf("") }
    var methodName by remember { mutableStateOf("") }
    var paramTypes by remember { mutableStateOf("java.lang.String") }
    var argIndex by remember { mutableStateOf("0") }
    var replaceMode by remember { mutableStateOf("arg") }
    var contextValue by remember { mutableStateOf("") }
    var invalidIndex by remember { mutableStateOf(false) }
    val items = drafts ?: loaded?.first.orEmpty()
    val autoEnabled = loaded?.second ?: true
    val autoSites = loaded?.third.orEmpty()

    StyleBottomSheet(title = "卡面入口位点", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            WcHero(
                eyebrow = "Hook 位点",
                headline = when {
                    autoSites.isNotEmpty() -> "自动探测已挂载 ${autoSites.size} 个入口"
                    items.any { it.enabled } -> "已配置 ${items.count { it.enabled }} 个入口位点"
                    else -> "等待自动探测"
                },
                message = "自动探测会按当前 Wallet 版本的类结构定位图片加载入口，无需填写混淆类名；下方手动位点仅在自动探测不到时作为兜底。",
                level = if (autoSites.isNotEmpty() || items.any { it.enabled }) StatusLevel.OK else StatusLevel.INFO,
            )
            Spacer(Modifier.height(14.dp))

            SectionHeader("自动探测")
            Spacer(Modifier.height(6.dp))
            when {
                !autoEnabled -> WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("自动探测已关闭", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("在「设置 → Hook 位点」重新开启后重开 Wallet，模块会自动定位入口。", role = ApkUiTextRole.Note)
                    }
                }
                autoSites.isEmpty() -> WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("尚未探测到入口", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("打开一次 Google Wallet 后，模块会扫描当前安装包的类结构并自动挂载图片加载入口。", role = ApkUiTextRole.Note)
                    }
                }
                else -> WcPanel(contentPadding = PaddingValues(0.dp)) {
                    autoSites.forEachIndexed { index, item ->
                        if (index > 0) RowDivider()
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WcIconBadge(
                                icon = R.drawable.ic_ui_search,
                                tint = com.uuapi.apkuikit.theme.statusColor(StatusLevel.OK),
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                ApkUiKitText(
                                    item.className.substringAfterLast('.'),
                                    role = ApkUiTextRole.ActionLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                ApkUiKitText(
                                    "${item.methodName}(${item.parameterTypes.joinToString(",")}) · 自动探测 · 无需手写",
                                    role = ApkUiTextRole.Note,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            SectionHeader("手动位点（兜底）")
            Spacer(Modifier.height(6.dp))
            if (items.isEmpty()) {
                WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("暂无位点", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("在下方填写类名、方法名与参数后添加到列表", role = ApkUiTextRole.Note)
                    }
                }
            } else {
                WcPanel(contentPadding = PaddingValues(0.dp)) {
                    items.forEachIndexed { index, item ->
                        if (index > 0) RowDivider()
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WcIconBadge(
                                icon = R.drawable.ic_ui_code,
                                tint = if (item.enabled) com.uuapi.apkuikit.theme.statusColor(StatusLevel.OK) else com.uuapi.apkuikit.theme.statusColor(StatusLevel.UNKNOWN),
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                ApkUiKitText(
                                    item.className.substringAfterLast('.'),
                                    role = ApkUiTextRole.ActionLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                ApkUiKitText(
                                    "${item.methodName}(${item.parameterTypes.joinToString(",")}) · ${item.replaceMode}#${item.urlArgIndex}" +
                                        if (item.context.isNotBlank()) " · ${item.context}" else "",
                                    role = ApkUiTextRole.Note,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            StyleSwitch(
                                checked = item.enabled,
                                onCheckedChange = { checked ->
                                    drafts = items.toMutableList().also { it[index] = item.copy(enabled = checked) }
                                },
                            )
                            Spacer(Modifier.width(6.dp))
                            StyleButton(
                                text = "删除",
                                onClick = { drafts = items.filterIndexed { i, _ -> i != index } },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            SectionHeader("新增位点")
            Spacer(Modifier.height(6.dp))
            StyleTextField(
                value = className,
                onValueChange = { className = it },
                label = "完整类名",
                placeholder = "com.google.android.apps.walletnfcrel.xxx",
                leadingIcon = { StyleIcon(R.drawable.ic_ui_code, null, Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StyleTextField(
                value = methodName,
                onValueChange = { methodName = it },
                label = "方法名",
                leadingIcon = { StyleIcon(R.drawable.ic_ui_edit, null, Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StyleTextField(
                value = paramTypes,
                onValueChange = { paramTypes = it },
                label = "参数类型（逗号分隔，可留空不限定）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StyleTextField(
                value = argIndex,
                onValueChange = { argIndex = it; invalidIndex = false },
                label = "URL 参数下标（从 0 开始）",
                errorText = if (invalidIndex) "请填写非负整数" else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StyleTextField(
                value = replaceMode,
                onValueChange = { replaceMode = it.trim().lowercase() },
                label = "替换方式（arg / result / observe）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StyleTextField(
                value = contextValue,
                onValueChange = { contextValue = it.trim().lowercase() },
                label = "上下文（留空自动 / list / tap / auto）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            StyleButton(
                text = "添加到列表",
                icon = R.drawable.ic_ui_add,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val index = argIndex.toIntOrNull()
                    if (index == null || index < 0) {
                        invalidIndex = true
                        return@StyleButton
                    }
                    if (className.isBlank() || methodName.isBlank()) {
                        toast.error("请填写完整类名与方法名")
                        return@StyleButton
                    }
                    val types = paramTypes.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    drafts = items + HookSignatureSpec(
                        className = className.trim(),
                        methodName = methodName.trim(),
                        parameterTypes = types,
                        urlArgIndex = index,
                        replaceMode = when (replaceMode) {
                            "result" -> "result"
                            "observe" -> "observe"
                            else -> "arg"
                        },
                        enabled = true,
                        context = contextValue,
                    )
                    className = ""
                    methodName = ""
                    paramTypes = "java.lang.String"
                    argIndex = "0"
                    replaceMode = "arg"
                    contextValue = ""
                },
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                StyleButton(
                    text = if (busy) "正在保存…" else "保存并停止",
                    primary = true,
                    loading = busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (busy) return@StyleButton
                        busy = true
                        val toSave = items
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { coordinator.saveHookSignatures(toSave) }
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
