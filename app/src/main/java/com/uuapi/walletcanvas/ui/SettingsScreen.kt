package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.motionDuration
import com.uuapi.apkuikit.motionEnabled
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

private data class SettingsSnapshot(
    val config: BridgeConfig,
    val status: StatusInfo,
    val configOk: Boolean,
    val statusOk: Boolean,
)

private fun loadSettingsSnapshot(bridge: BridgeStore): SettingsSnapshot {
    val snapshot = bridge.readUiSnapshot(includeSeen = false)
    return SettingsSnapshot(snapshot.config, snapshot.status, snapshot.configHealthy, snapshot.statusHealthy)
}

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
        val context = LocalContext.current
        var busy by remember { mutableStateOf(false) }
        var showRestoreAll by remember { mutableStateOf(false) }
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
                    // Re-read instead of trusting the snapshot: never export an empty fallback
                    // when the config file itself is unreadable.
                    val current = bridge.readConfigOrNull()
                        ?: return@runAction ApplyResult(false, "读取配置失败，未导出任何内容")
                    val json = BridgeStore.configToJson(current).toString(2)
                    val ok = runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                            ?: return@runCatching false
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
        val configOk = snap?.configOk == true
        val statusOk = snap?.statusOk == true
        val config = snap?.takeIf { it.configOk }?.config ?: BridgeConfig()
        val status = snap?.takeIf { it.statusOk }?.status ?: StatusInfo()

        val statusTag = when {
            snap != null && !statusOk -> "读取模块状态失败" to StatusLevel.WARN
            status.state == "active" ->
                if (status.replaceSites > 0) "模块已激活" to StatusLevel.OK else "卡面入口未就绪" to StatusLevel.WARN
            status.state == "observing" -> "正在定位卡面入口" to StatusLevel.INFO
            status.state == "unconfigured" -> "等待自动适配卡面入口" to StatusLevel.INFO
            status.state == "loading" -> "正在准备卡面入口" to StatusLevel.INFO
            status.state == "failed" -> "卡面入口适配失败" to StatusLevel.WARN
            else -> "等待模块状态" to StatusLevel.WARN
        }
        WcHero(
            eyebrow = statusTag.first,
            headline = "WalletCanvas ${BuildConfig.VERSION_NAME}",
            message = "io.github.uuapi.walletcanvas",
            level = statusTag.second,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (snap != null && !snap.configOk) {
            Spacer(Modifier.height(12.dp))
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取卡面配置失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "下面的开关、数量与颜色可能不是最新状态；已有配置没有被改动，请检查 root 权限后重试",
                        role = ApkUiTextRole.Note,
                    )
                    Spacer(Modifier.height(10.dp))
                    StyleButton(
                        text = "重新读取",
                        icon = R.drawable.ic_ui_refresh,
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (snap != null && !snap.statusOk) {
            Spacer(Modifier.height(12.dp))
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取模块状态失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "顶部模块状态可能不是最新状态，请检查 root 权限后重试",
                        role = ApkUiTextRole.Note,
                    )
                }
            }
        }

        SectionHeader("外观")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_palette,
                title = "外观与配色",
                summary = "COUI / MIUIX / Mochi / Material 四皮肤 · 主题色 · 磨砂底栏",
                onClick = onOpenAppearance,
            )
        }
        SectionHeader("自动化")
        GroupCard {
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_search,
                title = "自动适配卡面入口",
                summary = "按当前 Wallet 版本自动适配卡面入口，通常保持开启即可",
                checked = config.autoImageLoaderHook,
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setAutoImageLoaderHook(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_lock,
                title = "隐私素卡模式",
                summary = "全局切换为无徽标、无卡名的统一卡面",
                checked = config.globalMode == "privacy",
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setGlobalMode(if (enabled) "privacy" else "normal") }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_add,
                title = "新卡自动换肤",
                summary = "未单独设置的新卡自动套用内置默认设计（渐变）",
                checked = config.autoSkinNewCards,
                enabled = configOk,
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
                summary = "每次换肤、还原或改规则后自动备份配置到 Downloads/WalletCanvas/backups（保留最近 10 份）",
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
                summary = "系统夜间模式时全部卡片切换为内置 Carbon 设计",
                checked = config.rules.any { it.trigger == "dark_mode" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setDarkModeRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_clock,
                title = "定时换肤（每天 22:00–07:00）",
                summary = "夜间时段自动使用 Carbon 设计，白天按原设置显示",
                checked = config.rules.any { it.trigger == "schedule" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setScheduleRule(enabled, weekendOnly = false) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_clock,
                title = "周末定时换肤（周六日 22:00–07:00）",
                summary = "仅在周六、周日夜间时段使用 Carbon 设计",
                checked = config.rules.any { it.trigger == "schedule_weekend" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setScheduleRule(enabled, weekendOnly = true) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_star,
                title = "每日轮换",
                summary = "按日期在 10 套内置设计之间轮换（同一卡当天固定）",
                checked = config.rules.any { it.trigger == "daily_rotate" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setDailyRotateRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_brightness,
                title = "充电中换肤（棱镜）",
                summary = "充电或已充满时自动使用棱镜设计",
                checked = config.rules.any { it.trigger == "charging" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setChargingRule(enabled) }
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_level_warn,
                title = "低电量换肤（<20% → 碳纤）",
                summary = "电量低于 20% 时使用碳纤设计",
                checked = config.rules.any { it.trigger == "low_battery" && it.enabled },
                enabled = configOk,
            ) { enabled ->
                runAction { coordinator.setLowBatteryRule(enabled) }
            }
        }
        SectionHeader("隐私与安全")
        GroupCard {
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_lock,
                title = "应用锁",
                summary = "每次打开需验证 PIN / 图案 / 生物识别（下次打开生效）",
                checked = appLockEnabled,
            ) {
                appLockEnabled = it
                stateStore.appLockEnabled = it
            }
            RowDivider()
            SettingsSwitchRow(
                icon = R.drawable.ic_ui_verified,
                title = "防截屏",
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
                    if (configOk) "当前 #%06X · 作用于隐私素卡模式与单卡隐藏".format(currentColor and 0xFFFFFF)
                    else "暂时无法读取当前颜色；读取配置后可重新选择",
                    role = ApkUiTextRole.Note,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRIVACY_COLORS.forEach { (color, label) ->
                        PrivacyColorSwatch(
                            color = color,
                            label = label,
                            selected = configOk && currentColor == color,
                            enabled = configOk,
                            onClick = { runAction { coordinator.setPrivacyColor(color) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        SectionHeader("数据")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_palette,
                title = if (snap != null && !snap.configOk) "设计管理（读取失败）" else "设计管理（${config.designs.size} 个设计）",
                summary = "查看引用数、预览、重命名、删除，导出 / 导入设计包",
                onClick = { showDesignManager = true },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_download,
                title = "导出备份文件",
                summary = "把卡片、设计、规则与全部设置保存为备份文件",
                onClick = { exportLauncher.launch("walletcanvas-backup.json") },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "导入备份文件",
                summary = "选择之前导出的备份文件，整体替换当前配置并停止 Wallet，重新打开后生效",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_copy,
                title = "导出配置快照到时间线",
                summary = "把当前配置快照记录到时间线，便于回看",
                onClick = {
                    runAction {
                        val current = bridge.readConfigOrNull()
                            ?: return@runAction ApplyResult(false, "读取配置失败，操作未执行")
                        val json = BridgeStore.configToJson(current).toString(2)
                        // Store the snapshot itself (bounded so SharedPreferences stays small) rather
                        // than just its byte count, as the action title promises.
                        val detail = if (json.length > SNAPSHOT_LIMIT) {
                            json.take(SNAPSHOT_LIMIT) + "\n…（已截断）"
                        } else {
                            json
                        }
                        stateStore.addEvent(TimelineKind.BACKUP, "已导出配置快照", detail)
                        ApplyResult(true, "配置快照已记录到时间线")
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_code,
                title = "单次写入（OneShot）",
                summary = "临时 root 兼容方案：直接覆写某张卡的 Wallet 缓存图片（首次先备份原图）",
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
                title = "还原全部原图",
                summary = "清除全部换肤设置、规则与自动换肤并停止 Wallet；不卸载模块，自定义设计仍保留",
                onClick = { showRestoreAll = true },
            )
        }
        Spacer(Modifier.height(104.dp))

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
            message = "将清除全部卡面换肤设置、关闭条件换肤规则与自动换肤，并停止 Google Wallet；自定义设计仍保留，可随时重新套用。",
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

/**
 * Privacy-card colour swatch: springs down on press, lifts and grows a tinted ring when it is the
 * active colour, and fades its check mark in. Reduced motion snaps between the two states.
 */
@Composable
private fun PrivacyColorSwatch(
    color: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = motionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val select by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = motionDuration(200), easing = FastOutSlowInEasing),
        label = "privacySelect",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && motion) 0.92f else 1f + 0.06f * select,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "privacyScale",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.7f),
        animationSpec = tween(durationMillis = motionDuration(200)),
        label = "privacyRing",
    )
    val ringWidth by animateDpAsState(
        targetValue = if (selected) 2.5.dp else 1.dp,
        animationSpec = tween(durationMillis = motionDuration(200)),
        label = "privacyRingWidth",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = motionDuration(200)),
        label = "privacyLabel",
    )
    FColumn(
        modifier.clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(38.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape).background(Color(color))
                .border(width = ringWidth, color = ringColor, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            StyleIcon(
                icon = R.drawable.ic_ui_check,
                contentDescription = if (selected) "当前颜色" else null,
                modifier = Modifier.size(18.dp).graphicsLayer {
                    alpha = select
                    scaleX = 0.6f + 0.4f * select
                    scaleY = 0.6f + 0.4f * select
                },
                tint = Color.White,
            )
        }
        Spacer(Modifier.height(5.dp))
        ApkUiKitText(label, role = ApkUiTextRole.Note, maxLines = 1, color = labelColor)
    }
}

