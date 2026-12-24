package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.SettingsSwitchRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.BuildConfig
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.root.RootShell
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore

fun LazyListScope.SettingsScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    appearancePrefs: AppearancePrefs,
    onOpenAppearance: () -> Unit,
    toast: ToastHostState,
    onRefresh: () -> Unit,
) {
    item(key = "settings") {
        val config = bridge.readConfig()
        val status = bridge.readStatus()
        var showRestoreAll by remember { mutableStateOf(false) }
        var showHookEditor by remember { mutableStateOf(false) }

        Spacer(Modifier.height(16.dp))
        TopBarTitle("设置", "外观、自动化与数据")
        Spacer(Modifier.height(12.dp))
        GroupCard {
            GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                StatusTag(
                    text = if (status.state == "active") "模块已激活" else "等待 Hook 状态",
                    level = if (status.state == "active") StatusLevel.OK else StatusLevel.WARN,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "io.github.uuapi.walletcanvas · ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("外观")
        GroupCard {
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_view,
                title = "外观与配色",
                summary = "COUI / MIUIX / Mochi / Material 四皮肤 · 主题色 · 磨砂底栏",
                onClick = onOpenAppearance,
            )
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("Hook 位点")
        GroupCard {
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_search,
                title = "卡面入口位点（M0 探针）",
                summary = "当前 ${config.hookSignatures.count { it.enabled }} 个生效位点 · 填写当前 Wallet 版本类名与方法",
                onClick = { showHookEditor = true },
            )
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("自动化")
        GroupCard {
            SettingsSwitchRow(
                icon = android.R.drawable.ic_lock_idle_lock,
                title = "隐私素卡模式",
                summary = "全局切换为无徽标、无卡名的统一卡面",
                checked = config.globalMode == "privacy",
            ) {
                val r = coordinator.setGlobalMode(if (it) "privacy" else "normal")
                if (r.ok) toast.success(if (it) "已开启隐私素卡" else "已恢复") else toast.error(r.message)
                onRefresh()
            }
            RowDivider()
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_add,
                title = "新卡自动套肤",
                summary = "发现新卡面 URL 时按当前配方自动生成设计（A 级特色）",
                checked = stateStore.autoSkinNewCards,
            ) {
                stateStore.autoSkinNewCards = it
                val next = config.copy(autoSkinNewCards = it)
                bridge.writeConfig(next)
                onRefresh()
            }
            RowDivider()
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_rotate,
                title = "自愈巡检",
                summary = "校验挂载状态与编译图完整性（后续后台任务）",
                checked = stateStore.autoRestoreWatchdog,
            ) { stateStore.autoRestoreWatchdog = it }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("数据")
        GroupCard {
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_save,
                title = "导出配置备份",
                summary = "包含全部设计与卡面映射（JSON）",
                onClick = {
                    val json = BridgeStore.configToJson(config).toString(2)
                    stateStore.addEvent(
                        TimelineKind.BACKUP,
                        "已导出配置备份",
                        "${json.length} 字节",
                    )
                    toast.success("配置已导出到日志与事件")
                    onRefresh()
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_revert,
                title = "还原全部原图并卸载",
                summary = "清除所有映射并停止 Wallet，卸载后无残留自定义卡面",
                onClick = { showRestoreAll = true },
            )
        }
        Spacer(Modifier.height(96.dp))

        if (showHookEditor) {
            HookSignatureScreen(bridge, coordinator, toast, onDismiss = { showHookEditor = false }, onRefresh = onRefresh)
        }

        if (showRestoreAll) {
            AlertDialog(
                onDismissRequest = { showRestoreAll = false },
                title = { Text("还原全部原图") },
                text = { Text("将移除所有卡面映射并重启 Google Wallet，自定义设计仍保留以便后续重新启用。") },
                confirmButton = {
                    TextButton(onClick = {
                        val next = config.copy(cards = emptyMap(), globalMode = "normal")
                        bridge.writeConfig(next)
                        RootShell.forceStopWallet()
                        stateStore.addEvent(TimelineKind.RESTORE, "已还原全部原图")
                        showRestoreAll = false
                        toast.success("已还原全部原图")
                        onRefresh()
                    }) { Text("确认") }
                },
                dismissButton = { TextButton(onClick = { showRestoreAll = false }) { Text("取消") } },
            )
        }
    }
}
