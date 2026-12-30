package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BackupEntry
import com.uuapi.walletcanvas.core.state.StateStore
import com.uuapi.walletcanvas.core.state.backupSizeLabel
import com.uuapi.walletcanvas.core.state.backupTimeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lists the automatic backups saved under Downloads/WalletCanvas/backups and restores one of them
 * through the same path as importing a backup file (replace config, republish artworks, restart
 * Wallet), after a confirmation step. All reads and the restore run off the main thread.
 */
@Composable
fun AutoBackupSheet(
    stateStore: StateStore,
    coordinator: ArtworkCoordinator,
    toast: ToastHostState,
    onDismiss: () -> Unit,
    onRestored: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    val backups by rememberLoaded(reload) { stateStore.listBackups() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<BackupEntry?>(null) }

    fun restore(entry: BackupEntry) {
        if (busy) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = stateStore.readBackup(entry)
                        ?: return@runCatching ApplyResult(false, "读取这份备份失败，未做任何修改")
                    coordinator.importConfigText(text)
                }.getOrElse { ApplyResult(false, it.message ?: "恢复失败") }
            }
            busy = false
            if (result.ok) toast.success(result.message) else toast.error(result.message)
            reload++
            onRestored()
        }
    }

    StyleBottomSheet(title = "自动备份", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            ApkUiKitText(
                "每次换肤、还原或修改规则后会自动保存在下载目录的 WalletCanvas/backups 中，最多保留最近 10 份。选择一份即可恢复。",
                role = ApkUiTextRole.Note,
            )
            Spacer(Modifier.height(12.dp))
            val list = backups
            when {
                list == null -> ApkUiKitText("正在读取备份…", role = ApkUiTextRole.Note)
                list.isEmpty() -> WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("还没有自动备份", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText(
                            "开启「自动本地备份」并套用卡面、还原卡片或修改规则后，备份会出现在这里。",
                            role = ApkUiTextRole.Note,
                        )
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.forEach { entry ->
                            WcPanel(contentPadding = PaddingValues(14.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        ApkUiKitText(backupTimeLabel(entry.timestamp), role = ApkUiTextRole.ActionLabel)
                                        Spacer(Modifier.height(2.dp))
                                        ApkUiKitText(backupSizeLabel(entry.sizeBytes), role = ApkUiTextRole.Note)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    StyleButton(
                                        text = "恢复",
                                        icon = R.drawable.ic_ui_refresh,
                                        enabled = !busy,
                                        onClick = { pending = entry },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    StyleButton(
                        text = "刷新备份列表",
                        icon = R.drawable.ic_ui_refresh,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { reload++ },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pending?.let { entry ->
        ConfirmDialog(
            visible = true,
            title = "恢复 ${backupTimeLabel(entry.timestamp)} 的备份？",
            message = "会用这份备份整体替换当前配置（卡片、设计、规则与全部设置）并停止 Google Wallet，重新打开后生效。",
            confirmLabel = "恢复",
            dismissLabel = "取消",
            destructive = true,
            onConfirm = {
                pending = null
                restore(entry)
            },
            onDismiss = { pending = null },
        )
    }
}
