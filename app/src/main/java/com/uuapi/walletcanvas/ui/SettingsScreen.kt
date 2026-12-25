package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Column as FColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.SettingsSwitchRow
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.BuildConfig
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Upper bound for the config snapshot stored in a timeline event (SharedPreferences-backed). */
private const val SNAPSHOT_LIMIT = 4000

private val PRIVACY_COLORS = listOf(
    0xFF262A32.toInt() to "深灰",
    0xFF000000.toInt() to "黑",
    0xFF0F172A.toInt() to "深蓝",
    0xFF064E3B.toInt() to "深绿",
    0xFF4C0519.toInt() to "酒红",
)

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
    showHookEditorInitially: Boolean = false,
) {
    item(key = "settings") {
        val snapshot by rememberLoaded(revision) { loadSettingsSnapshot(bridge) }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        var busy by remember { mutableStateOf(false) }
        var showRestoreAll by remember { mutableStateOf(false) }
        var showHookEditor by remember { mutableStateOf(showHookEditorInitially) }
        var showOneShot by remember { mutableStateOf(false) }
        var showDesignManager by remember { mutableStateOf(false) }
        // StateStore properties are plain SharedPreferences reads, not Compose state: mirror them
        // locally so toggling a switch recomposes immediately instead of waiting for a tab switch.
        var autoRestoreWatchdog by remember { mutableStateOf(stateStore.autoRestoreWatchdog) }
        var autoBackupEnabled by remember { mutableStateOf(stateStore.autoBackupEnabled) }
        var appLockEnabled by remember { mutableStateOf(stateStore.appLockEnabled) }
        var secureScreen by remember { mutableStateOf(stateStore.secureScreen) }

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
                    val current = snapshot?.config ?: BridgeConfig()
                    val json = BridgeStore.configToJson(current).toString(2)
                    val ok = runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                    ApplyResult(ok, if (ok) "备份文件已导出" else "导出失败")
                }
            }
        }
        val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runAction {
                    val text = runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                    val parsed = text?.let { runCatching { BridgeStore.configFromJson(JSONObject(it)) }.getOrNull() }
                    if (parsed == null) ApplyResult(false, "不是有效的 WalletCanvas 备份文件")
                    else coordinator.importConfig(parsed)
                }
            }
        }

        WcPageTitle("设置", "外观、自动化与数据")
        Spacer(Modifier.height(12.dp))

        val snap = snapshot
        val config = snap?.config ?: BridgeConfig()
        val status = snap?.status ?: StatusInfo()

        val statusTag = when (status.state) {
            "active" -> if (status.replaceSites > 0) "模块已激活" to StatusLevel.OK else "无可替换入口" to StatusLevel.WARN
            "observing" -> "仅挂载观察位点" to StatusLevel.WARN
            "unconfigured" -> "尚未配置卡面入口" to StatusLevel.WARN
            "loading" -> "正在加载 Hook" to StatusLevel.INFO
            "failed" -> "卡面入口挂载失败" to StatusLevel.WARN
            else -> "等待 Hook 状态" to StatusLevel.WARN
        }
        WcHero(
            eyebrow = statusTag.first,
            headline = "WalletCanvas ${BuildConfig.VERSION_NAME}",
            message = "io.github.uuapi.walletcanvas",
            level = statusTag.second,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        SectionHeader("外观")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_palette,
                title = "外观与配色",
                summary = "COUI / MIUIX / Mochi / Material 四皮肤 · 主题色 · 磨砂底栏",
                onClick = onOpenAppearance,
            )
        }
        SectionHeader("Hook 位点")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_code,
                title = "卡面入口位点（M0 探针）",
                summary = "当前 ${config.hookSignatures.count { it.enabled }} 个生效位点 · 填写当前 Wallet 版本类名与方法",
                onClick = { showHookEditor = true },
            )
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_search,
                title = "自动探测图片加载入口（实验）",
                summary = "尝试 Hook Glide / Coil 的加载入口，免填混淆类名；识别结果会出现在卡片页",
                checked = config.autoImageLoaderHook,
            ) { enabled ->
                runAction { coordinator.setAutoImageLoaderHook(enabled) }
            }
        }
        SectionHeader("自动化")
        GroupCard {
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_lock,
                title = "隐私素卡模式",
                summary = "全局切换为无徽标、无卡名的统一卡面",
                checked = config.globalMode == "privacy",
            ) { enabled ->
                runAction { coordinator.setGlobalMode(if (enabled) "privacy" else "normal") }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_add,
                title = "新卡自动套肤",
                summary = "未单独映射的新卡自动使用内置默认设计（渐变）",
                checked = config.autoSkinNewCards,
            ) { enabled ->
                runAction { coordinator.setAutoSkinNewCards(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_refresh,
                title = "自愈巡检（打开应用时自动执行）",
                summary = "校验卡面图片是否完整，缺失时按设计重新生成",
                checked = autoRestoreWatchdog,
            ) {
                autoRestoreWatchdog = it
                stateStore.autoRestoreWatchdog = it
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_download,
                title = "自动本地备份",
                summary = "每次套用或导入后把 config.json 写入 Downloads/WalletCanvas/backups（保留最近 10 份）",
                checked = autoBackupEnabled,
            ) {
                autoBackupEnabled = it
                stateStore.autoBackupEnabled = it
            }
        }
        SectionHeader("场景规则")
        GroupCard {
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_brightness,
                title = "深色自动换肤",
                summary = "系统夜间模式时全部卡片切换为内置 Carbon 设计（由 Hook 进程判定）",
                checked = config.rules.any { it.trigger == "dark_mode" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setDarkModeRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_clock,
                title = "定时换肤（每天 22:00–07:00）",
                summary = "本地时间落在夜间时段时使用 Carbon 设计，白天恢复原映射",
                checked = config.rules.any { it.trigger == "schedule" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setScheduleRule(enabled, weekendOnly = false) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_clock,
                title = "周末定时换肤（周六日 22:00–07:00）",
                summary = "仅在周六、周日夜间时段使用 Carbon 设计",
                checked = config.rules.any { it.trigger == "schedule_weekend" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setScheduleRule(enabled, weekendOnly = true) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_star,
                title = "每日轮换",
                summary = "按日期在 10 套内置设计之间轮换（同一卡当天固定）",
                checked = config.rules.any { it.trigger == "daily_rotate" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setDailyRotateRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_brightness,
                title = "充电中换肤（棱镜）",
                summary = "读取电池状态文件，充电或已充满时使用棱镜设计",
                checked = config.rules.any { it.trigger == "charging" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setChargingRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_level_warn,
                title = "低电量换肤（<20% → 碳纤）",
                summary = "电量低于 20% 时使用碳纤设计",
                checked = config.rules.any { it.trigger == "low_battery" && it.enabled },
            ) { enabled ->
                runAction { coordinator.setLowBatteryRule(enabled) }
            }
        }
        SectionHeader("隐私与安全")
        GroupCard {
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_lock,
                title = "应用锁（设备凭证）",
                summary = "每次打开需验证 PIN / 图案 / 生物识别（下次打开生效）",
                checked = appLockEnabled,
            ) {
                appLockEnabled = it
                stateStore.appLockEnabled = it
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_verified,
                title = "防截屏（FLAG_SECURE）",
                summary = "阻止截屏与最近任务缩略图，立即生效",
                checked = secureScreen,
            ) { enabled ->
                secureScreen = enabled
                stateStore.secureScreen = enabled
                (context as? android.app.Activity)?.let { activity ->
                    if (enabled) {
                        activity.window.setFlags(
                            android.view.WindowManager.LayoutParams.FLAG_SECURE,
                            android.view.WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    } else {
                        activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
            RowDivider()
            GroupBlockColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                val currentColor = if (config.privacyColor != 0) config.privacyColor else 0xFF262A32.toInt()
                ApkUiKitText("隐私素卡颜色", role = ApkUiTextRole.ActionLabel)
                Spacer(Modifier.height(2.dp))
                ApkUiKitText(
                    "当前 #%06X（作用于全局隐私模式与单卡隐藏）".format(currentColor and 0xFFFFFF),
                    role = ApkUiTextRole.Note,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRIVACY_COLORS.forEach { (color, label) ->
                        val selected = currentColor == color
                        FColumn(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                                runAction { coordinator.setPrivacyColor(color) }
                            }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape).background(Color(color))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    StyleIcon(
                                        icon = R.drawable.ic_ui_check,
                                        contentDescription = "当前颜色",
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.White,
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            ApkUiKitText(label, role = ApkUiTextRole.Note, maxLines = 1, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        SectionHeader("数据")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_palette,
                title = "设计管理（${config.designs.size} 个设计）",
                summary = "查看引用数、预览、重命名、删除，导出 / 导入设计包",
                onClick = { showDesignManager = true },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_download,
                title = "导出备份文件",
                summary = "把完整 config.json（卡片 / 设计 / 规则 / 位点）保存为 JSON 文件",
                onClick = { exportLauncher.launch("walletcanvas-backup.json") },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "导入备份文件",
                summary = "选择之前导出的 JSON，整体替换当前配置并停止 Wallet，重新打开后生效",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_copy,
                title = "导出配置快照到时间线",
                summary = "把当前 config.json 快照记录到时间线（JSON）",
                onClick = {
                    runAction {
                        val json = BridgeStore.configToJson(config).toString(2)
                        // Store the snapshot itself (bounded so SharedPreferences stays small) rather
                        // than just its byte count, as the action title promises.
                        val detail = if (json.length > SNAPSHOT_LIMIT) {
                            json.take(SNAPSHOT_LIMIT) + "\n…（已截断，完整快照 ${json.length} 字节）"
                        } else {
                            json
                        }
                        stateStore.addEvent(TimelineKind.BACKUP, "已导出配置快照", detail)
                        ApplyResult(true, "配置快照已记录到时间线（${json.length} 字节）")
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_code,
                title = "单次写入缓存（OneShot）",
                summary = "临时 root 兼容：原地覆写某张卡的 Glide 缓存文件（首次先备份原图）",
                onClick = { showOneShot = true },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_verified,
                title = "立即执行自愈巡检",
                summary = "检查已引用卡面图片是否缺失，并重新生成",
                onClick = { runAction { coordinator.selfHeal() } },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "还原全部原图并停用",
                summary = "清除所有映射、规则与自动套肤并停止 Wallet，重新打开后生效；不卸载模块，自定义设计仍保留",
                onClick = { showRestoreAll = true },
            )
        }
        Spacer(Modifier.height(104.dp))

        if (showHookEditor) {
            HookSignatureScreen(bridge, coordinator, toast, onDismiss = { showHookEditor = false }, onRefresh = onRefresh)
        }

        if (showOneShot) {
            OneShotScreen(bridge, toast, onDismiss = { showOneShot = false })
        }

        if (showDesignManager) {
            DesignManagerScreen(
                bridge = bridge,
                coordinator = coordinator,
                toast = toast,
                onDismiss = { showDesignManager = false },
                onRefresh = onRefresh,
            )
        }

        ConfirmDialog(
            visible = showRestoreAll,
            title = "还原全部原图",
            message = "将移除所有卡面映射、关闭条件换肤规则与自动套肤，并停止 Google Wallet；自定义设计仍保留以便后续重新启用。",
            confirmLabel = "确认",
            dismissLabel = "取消",
            destructive = true,
            onConfirm = {
                showRestoreAll = false
                runAction { coordinator.restoreAll() }
            },
            onDismiss = { showRestoreAll = false },
        )
    }
}
