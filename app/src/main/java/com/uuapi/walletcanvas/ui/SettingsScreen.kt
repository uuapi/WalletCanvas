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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.root.RootShell
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SettingsSnapshot(val config: BridgeConfig, val status: StatusInfo)

private fun loadSettingsSnapshot(bridge: BridgeStore): SettingsSnapshot =
    SettingsSnapshot(bridge.readConfig(), bridge.readStatus())

fun LazyListScope.SettingsScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    appearancePrefs: AppearancePrefs,
    revision: Int,
    onOpenAppearance: () -> Unit,
    toast: ToastHostState,
    onRefresh: () -> Unit,
) {
    item(key = "settings") {
        val snapshot by rememberLoaded(revision) { loadSettingsSnapshot(bridge) }
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var showRestoreAll by remember { mutableStateOf(false) }
        var showHookEditor by remember { mutableStateOf(false) }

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

        Spacer(Modifier.height(16.dp))
        TopBarTitle("设置", "外观、自动化与数据")
        Spacer(Modifier.height(12.dp))

        val snap = snapshot
        val config = snap?.config ?: BridgeConfig()
        val status = snap?.status ?: StatusInfo()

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
            RowDivider()
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_compass,
                title = "自动探测图片加载入口（实验）",
                summary = "尝试 Hook Glide / Coil 的加载入口，免填混淆类名；识别结果会出现在卡片页",
                checked = config.autoImageLoaderHook,
            ) { enabled ->
                runAction { coordinator.setAutoImageLoaderHook(enabled) }
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("自动化")
        GroupCard {
            SettingsSwitchRow(
                icon = android.R.drawable.ic_lock_idle_lock,
                title = "隐私素卡模式",
                summary = "全局切换为无徽标、无卡名的统一卡面",
                checked = config.globalMode == "privacy",
            ) { enabled ->
                runAction { coordinator.setGlobalMode(if (enabled) "privacy" else "normal") }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_add,
                title = "新卡自动套肤",
                summary = "未单独映射的新卡自动使用内置默认设计（violet）",
                checked = config.autoSkinNewCards,
            ) { enabled ->
                runAction { coordinator.setAutoSkinNewCards(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_rotate,
                title = "自愈巡检（打开应用时自动执行）",
                summary = "校验卡面图片是否完整，缺失时按设计重新生成",
                checked = stateStore.autoRestoreWatchdog,
            ) { stateStore.autoRestoreWatchdog = it }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("场景规则")
        GroupCard {
            SettingsSwitchRow(
                icon = android.R.drawable.ic_menu_view,
                title = "深色自动换肤",
                summary = "系统夜间模式时全部卡片切换为内置 Midnight 设计（由 Hook 进程判定）",
                checked = config.rules.any { it.trigger == "dark_mode" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setDarkModeRule(enabled) }
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("数据")
        GroupCard {
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_save,
                title = "导出配置备份",
                summary = "将当前 config.json 快照记录到时间线（JSON）",
                onClick = {
                    runAction {
                        val json = BridgeStore.configToJson(config).toString(2)
                        stateStore.addEvent(TimelineKind.BACKUP, "已导出配置备份", "${json.length} 字节")
                        ApplyResult(true, "配置快照已记录到时间线")
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_manage,
                title = "立即执行自愈巡检",
                summary = "检查已引用卡面图片是否缺失，并重新生成",
                onClick = { runAction { coordinator.selfHeal() } },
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
                        showRestoreAll = false
                        runAction {
                            val next = config.copy(cards = emptyMap(), globalMode = "normal")
                            if (!bridge.writeConfig(next)) {
                                ApplyResult(false, "写入配置失败，请检查 root 权限")
                            } else {
                                RootShell.forceStopWallet()
                                stateStore.addEvent(TimelineKind.RESTORE, "已还原全部原图")
                                ApplyResult(true, "已还原全部原图")
                            }
                        }
                    }) { Text("确认") }
                },
                dismissButton = { TextButton(onClick = { showRestoreAll = false }) { Text("取消") } },
            )
        }
    }
}
