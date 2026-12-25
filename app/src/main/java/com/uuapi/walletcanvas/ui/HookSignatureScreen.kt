package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** M0 probe configuration: users supply obfuscated class/method signatures observed in their
 *  Google Wallet build, avoiding hardcoded names that break on every Wallet update. */
@Composable
fun HookSignatureScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val loaded by rememberLoaded(Unit) { bridge.readConfig().hookSignatures }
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
    val items = drafts ?: loaded.orEmpty()

    StyleBottomSheet(title = "卡面入口位点 · M0", onDismissRequest = onDismiss) {
        ApkUiKitText(
            "填写当前 Google Wallet 版本中加载卡面 URL 的类与方法；留空则模块仅记录状态，不改动原卡面。",
            role = ApkUiTextRole.Note,
        )
        Spacer(Modifier.height(12.dp))
        Text("已配置位点（${items.size}）", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (items.isEmpty()) {
            ApkUiKitText("暂无位点，请先在下方添加", role = ApkUiTextRole.Note)
        } else {
            items.forEachIndexed { index, item ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = item.enabled, onCheckedChange = { checked ->
                        drafts = items.toMutableList().also { it[index] = item.copy(enabled = checked) }
                    })
                    Column(Modifier.weight(1f)) {
                        Text(item.className.substringAfterLast('.'), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${item.methodName}(${item.parameterTypes.joinToString(",")}) · ${item.replaceMode}#${item.urlArgIndex}" +
                                if (item.context.isNotBlank()) " · ${item.context}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = {
                        drafts = items.filterIndexed { i, _ -> i != index }
                    }) { Text("删除") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("新增位点", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = className,
            onValueChange = { className = it },
            label = { Text("完整类名") },
            placeholder = { Text("com.google.android.apps.walletnfcrel.xxx") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = methodName,
            onValueChange = { methodName = it },
            label = { Text("方法名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = paramTypes,
            onValueChange = { paramTypes = it },
            label = { Text("参数类型（逗号分隔，可留空不限定）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = argIndex,
                onValueChange = { argIndex = it; invalidIndex = false },
                label = { Text("URL 参数下标") },
                singleLine = true,
                isError = invalidIndex,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = replaceMode,
                onValueChange = { replaceMode = it.trim().lowercase() },
                label = { Text("arg / result / observe") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = contextValue,
            onValueChange = { contextValue = it.trim().lowercase() },
            label = { Text("上下文（留空自动 / list / tap / auto）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                val index = argIndex.toIntOrNull()
                if (index == null || index < 0) {
                    invalidIndex = true
                    return@OutlinedButton
                }
                if (className.isBlank() || methodName.isBlank()) {
                    toast.error("请填写完整类名与方法名")
                    return@OutlinedButton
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
            modifier = Modifier.fillMaxWidth(),
        ) { Text("添加到列表") }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
            StyleButton(
                text = if (busy) "正在保存…" else "保存并重启 Wallet",
                modifier = Modifier.weight(1f),
                onClick = {
                    if (busy) return@StyleButton
                    busy = true
                    val toSave = items
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { coordinator.saveHookSignatures(toSave) }
                                .getOrElse { com.uuapi.walletcanvas.core.model.ApplyResult(false, it.message ?: "保存失败") }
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
