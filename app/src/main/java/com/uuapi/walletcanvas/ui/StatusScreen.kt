package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.MorphDigits
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.motionDuration
import com.uuapi.apkuikit.motionEnabled
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.core.model.ApplyResult
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.root.RootShell
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.HitSample
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class StatusSnapshot(
    val status: StatusInfo,
    val config: BridgeConfig,
    val configOk: Boolean,
    val statusOk: Boolean,
    val seenOk: Boolean,
    val rootOk: Boolean,
    val seenCount: Int,
    val seenRecords: Int,
    val walletVersionName: String?,
    val previousWalletVersion: String?,
    val walletUpdateWarning: Boolean,
    val hitSamples: List<HitSample>,
)

private fun loadStatusSnapshot(
    bridge: BridgeStore,
    stateStore: StateStore,
    context: android.content.Context,
): StatusSnapshot {
    // One root round trip for config + status + seen; the root check stays separate so missing
    // root permission is reported as such instead of as empty data.
    val snapshot = bridge.readUiSnapshot(includeSeen = true)
    val status = snapshot.status
    val config = snapshot.config
    val rootOk = RootShell.hasRoot()
    val seen = snapshot.seen.orEmpty()
    val walletVersionName = runCatching {
        context.packageManager.getPackageInfo(RootShell.WALLET_PACKAGE, 0).versionName
    }.getOrNull()
    val previous = stateStore.activeWalletVersion
    if (status.state == "active" && !walletVersionName.isNullOrBlank()) {
        stateStore.activeWalletVersion = walletVersionName
    }
    val updateWarning = !walletVersionName.isNullOrBlank() &&
        previous != null && previous != walletVersionName && status.hookSites == 0
    // Only chart samples from a readable status; a failed read would show up as a fake drop to 0.
    if (snapshot.statusHealthy) stateStore.addHitSample(status.resolveCount, status.hitCount)
    return StatusSnapshot(
        status = status,
        config = config,
        configOk = snapshot.configHealthy,
        statusOk = snapshot.statusHealthy,
        seenOk = snapshot.seenHealthy,
        rootOk = rootOk,
        // seen.json holds one line per observation; the user-facing count is distinct cards.
        seenCount = seen.distinctBy { it.sha256 }.size,
        seenRecords = seen.size,
        walletVersionName = walletVersionName,
        previousWalletVersion = previous,
        walletUpdateWarning = updateWarning,
        hitSamples = stateStore.hitSamples(),
    )
}

fun LazyListScope.StatusScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    revision: Int,
    onRefresh: () -> Unit,
    toast: ToastHostState,
) {
    item(key = "status") {
        val context = androidx.compose.ui.platform.LocalContext.current
        val snapshot by rememberLoaded(revision) { loadStatusSnapshot(bridge, stateStore, context) }
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var confirmClearSeen by remember { mutableStateOf(false) }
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

        WcPageTitle("WalletCanvas", "为 Google Wallet 卡面换上新外观")
        Spacer(Modifier.height(12.dp))

        val snap = snapshot
        if (snap == null) {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(20.dp)) {
                    ApkUiKitText("正在读取状态…", role = ApkUiTextRole.Note)
                }
            }
            Spacer(Modifier.height(96.dp))
            return@item
        }

        val status = snap.status
        val config = snap.config
        val rootOk = snap.rootOk
        val seenCount = snap.seenCount
        val activeCount = config.cards.count { it.value.enabled }
        val level = when {
            !snap.statusOk -> StatusLevel.WARN
            snap.walletUpdateWarning -> StatusLevel.WARN
            status.state == "active" && status.replaceSites > 0 -> StatusLevel.OK
            status.state == "active" || status.state == "loading" -> StatusLevel.INFO
            else -> StatusLevel.WARN
        }
        val conclusion = when {
            !snap.statusOk -> "读取模块状态失败"
            snap.walletUpdateWarning ->
                "Google Wallet 已更新（${snap.previousWalletVersion} → ${snap.walletVersionName}），重新打开即可自动适配"
            status.state == "active" && status.replaceSites > 0 -> "卡面替换生效中"
            status.state == "active" -> "卡面入口正在准备中，请稍候"
            status.state == "observing" -> "正在定位卡面入口，浏览一次 Google Wallet 即可完成"
            status.state == "unconfigured" -> "打开一次 Google Wallet，模块会自动准备卡面入口"
            status.state == "loading" -> "正在准备卡面入口"
            status.state == "failed" -> "当前 Wallet 版本暂未适配，请重新打开 Wallet 再试"
            else -> "尚未收到模块状态，请打开一次 Google Wallet"
        }
        // User-facing summary derived from state only; status.message carries hook-side details
        // (site counts, observer notes) that belong in the diagnostic report, not the main UI.
        val statusLine = when {
            !snap.statusOk -> "暂时读不到模块的运行状态，请检查 root 权限后刷新重试"
            snap.walletUpdateWarning -> "新版本首次打开时会自动重新适配卡面入口，无需手动设置"
            status.state == "active" && status.replaceSites > 0 -> "卡面入口已就绪，已套用的卡片会自动显示所选设计"
            status.state == "active" -> "正在准备卡面入口，稍后重新打开 Wallet 即可"
            status.state == "observing" -> "还没定位到卡面入口，打开并浏览一次 Google Wallet 后会自动完成"
            status.state == "unconfigured" -> "打开一次 Google Wallet，模块会自动完成设置"
            status.state == "loading" -> "正在准备卡面入口…"
            status.state == "failed" -> "当前 Wallet 版本未能自动适配，可以重新打开 Wallet 再试，或复制诊断报告反馈"
            else -> "打开一次 Google Wallet 后会自动完成检测"
        }

        WcHero(
            eyebrow = "运行状态",
            headline = conclusion,
            message = statusLine,
            level = level,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStat("${status.resolveCount}", "次检查")
                HeroStat("${status.hitCount}", "次替换")
                HeroStat("${if (status.replaceSites > 0) "就绪" else "待处理"}", "卡面入口")
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!snap.configOk) {
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取卡面配置失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "下面显示的卡片与设计数量可能不完整；已有配置没有被改动，请检查 root 权限后刷新重试",
                        role = ApkUiTextRole.Note,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (!snap.statusOk) {
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取模块状态失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "下面显示的卡面入口与检查、替换次数可能没有更新，请检查 root 权限后刷新重试",
                        role = ApkUiTextRole.Note,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (!snap.seenOk) {
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(14.dp)) {
                    ApkUiKitText("读取已识别记录失败", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(
                        "下面显示的已识别卡面数量可能不完整；已有记录没有被改动，请检查 root 权限后刷新重试",
                        role = ApkUiTextRole.Note,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WcMetricTile(
                icon = R.drawable.ic_ui_verified,
                label = "Root 权限",
                value = if (rootOk) "可用" else "不可用",
                statusText = if (rootOk) "正常" else "待处理",
                level = if (rootOk) StatusLevel.OK else StatusLevel.WARN,
                caption = "写入卡面配置与停止 Wallet",
                modifier = Modifier.weight(1f),
            )
            WcMetricTile(
                icon = R.drawable.ic_ui_code,
                label = "卡面入口",
                value = if (status.replaceSites > 0) "已就绪" else "待处理",
                statusText = if (status.replaceSites > 0) "正常" else "待处理",
                level = if (status.replaceSites > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = if (status.replaceSites > 0) "自动适配当前 Wallet 版本" else "打开 Wallet 后自动适配",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WcMetricTile(
                icon = R.drawable.ic_ui_palette,
                label = "已换肤卡片",
                value = "$activeCount",
                statusText = if (activeCount > 0) "生效中" else "未换肤",
                level = if (activeCount > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = "已启用换肤的卡片",
                modifier = Modifier.weight(1f),
            )
            WcMetricTile(
                icon = R.drawable.ic_ui_search,
                label = "已识别卡面",
                value = "$seenCount",
                statusText = if (seenCount > 0) "正常" else "待处理",
                level = if (seenCount > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = "Wallet 加载过的卡面（已去重）",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))

        SectionHeader("检查项")
        GroupCard {
            WcCheckRow("Root 权限", rootOk, "写入卡面配置与停止 Wallet 所必需")
            RowDivider()
            WcCheckRow("LSPosed 模块", status.state != "idle", if (status.state != "idle") "已在 Google Wallet 中生效" else "打开一次 Google Wallet 后自动检测")
            RowDivider()
            WcCheckRow(
                "卡面入口",
                status.replaceSites > 0,
                when {
                    status.replaceSites > 0 -> "已自动适配当前 Wallet 版本"
                    status.state == "observing" -> "已连接，浏览一次 Wallet 卡片即可完成定位"
                    status.state == "unconfigured" -> "打开一次 Google Wallet 后自动完成"
                    status.state == "loading" -> "正在准备卡面入口…"
                    else -> "打开一次 Google Wallet 后自动适配"
                },
            )
            RowDivider()
            WcCheckRow(
                "替换统计",
                status.hitCount > 0,
                "已检查 ${status.resolveCount} 次 · 已替换 ${status.hitCount} 次" +
                    if (status.lastResolve.isNotBlank()) " · 最近替换 ${status.lastResolve.take(48)}" else "",
            )
            RowDivider()
            WcCheckRow(
                "Wallet 版本",
                !snap.walletUpdateWarning,
                when {
                    snap.walletUpdateWarning ->
                        "已从 ${snap.previousWalletVersion} 更新到 ${snap.walletVersionName}，重新打开 Wallet 即可自动适配"
                    !snap.walletVersionName.isNullOrBlank() -> "已安装 ${snap.walletVersionName}"
                    status.walletVersion.isNotBlank() -> status.walletVersion
                    else -> "未知"
                },
            )
        }

        if (snap.hitSamples.size >= 2) {
            SectionHeader("替换趋势（最近 ${snap.hitSamples.size} 次采样）")
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    HitSparkline(samples = snap.hitSamples)
                    Spacer(Modifier.height(8.dp))
                    val last = snap.hitSamples.last()
                    val ratio = if (last.resolve > 0) last.hit * 100 / last.resolve else 0
                    ApkUiKitText("累计检查 ${last.resolve} 次 · 替换 ${last.hit} 次 · 替换率 $ratio%", role = ApkUiTextRole.Note)
                }
            }
        }

        SectionHeader("快捷操作")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "重新检测",
                summary = "读取最新模块状态与已识别卡面",
                onClick = onRefresh,
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_lock,
                title = "停止 Wallet",
                summary = "强制停止 Google Wallet，下次打开重新加载模块与卡面",
                onClick = {
                    runAction {
                        val r = RootShell.forceStopWallet()
                        ApplyResult(r.ok, if (r.ok) "已停止 Wallet，重新打开即可" else "停止失败：${r.stderr.take(60)}")
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_delete,
                title = "清空已识别记录",
                summary = "清除已记录的卡面加载地址，重新打开 Wallet 浏览卡片可再次识别",
                onClick = { confirmClearSeen = true },
            )
        }

        SectionHeader("诊断与修复")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_report,
                title = "记录诊断报告",
                summary = "包含运行状态、卡面数量等诊断信息（已脱敏）",
                onClick = {
                    val report = buildReport(status, config, rootOk, seenCount, snap.seenRecords, snap.walletVersionName)
                    stateStore.addEvent(TimelineKind.STATUS, "诊断报告", report)
                    toast.success("诊断报告已记录到时间线")
                    onRefresh()
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_share,
                title = "分享诊断报告",
                summary = "通过系统分享面板发送脱敏报告文本",
                onClick = {
                    val report = buildReport(status, config, rootOk, seenCount, snap.seenRecords, snap.walletVersionName)
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "WalletCanvas diagnostics")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(Intent.createChooser(send, "分享诊断报告"))
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_copy,
                title = "复制诊断报告",
                summary = "复制脱敏报告文本到剪贴板",
                onClick = {
                    val report = buildReport(status, config, rootOk, seenCount, snap.seenRecords, snap.walletVersionName)
                    runCatching {
                        val manager = context.getSystemService(android.content.ClipboardManager::class.java)
                        manager?.setPrimaryClip(
                            android.content.ClipData.newPlainText("WalletCanvas diagnostics", report),
                        )
                    }
                    toast.success("诊断报告已复制")
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_verified,
                title = "一键修复",
                summary = "补全缺失的卡面图片、清空已识别记录并停止 Wallet，重新打开后生效",
                onClick = {
                    runAction {
                        val heal = coordinator.selfHeal()
                        val cleared = bridge.clearSeen()
                        RootShell.forceStopWallet()
                        val clearText = if (cleared) "已清空已识别记录" else "清空已识别记录失败"
                        ApplyResult(
                            cleared,
                            "${heal.message}；$clearText；已停止 Wallet，重新打开后生效",
                        )
                    }
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_clock,
                title = "最近状态更新",
                summary = if (status.lastUpdate > 0) {
                    formatTime(status.lastUpdate)
                } else "暂无",
                onClick = onRefresh,
            )
        }
        if (confirmClearSeen) {
            ConfirmDialog(
                visible = true,
                title = "清空已识别记录？",
                message = "将清除已记录的 ${snap.seenCount} 张卡面加载地址（共 ${snap.seenRecords} 条记录），重新打开 Wallet 浏览卡片后可再次识别；此操作不可撤销。",
                confirmLabel = "清空",
                dismissLabel = "取消",
                destructive = true,
                onConfirm = {
                    confirmClearSeen = false
                    runAction {
                        val ok = bridge.clearSeen()
                        ApplyResult(ok, if (ok) "已清空已识别记录" else "清空失败，请检查 root 权限")
                    }
                },
                onDismiss = { confirmClearSeen = false },
            )
        }
        Spacer(Modifier.height(104.dp))
    }
}

@Composable
private fun HeroStat(value: String, label: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MorphDigits(
            value = value,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
        )
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.86f))
    }
}

/** Mini area chart of hit ratio (hit / resolve) over the recorded samples, drawn in brand colours. */
@Composable
private fun HitSparkline(samples: List<HitSample>) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val motion = motionEnabled()
    // Entry animation: the curve grows up from the baseline while its dots pop in. Snaps
    // straight to the final frame when motion is reduced.
    val reveal = remember { Animatable(1f) }
    val revealMillis = motionDuration(760)
    LaunchedEffect(samples, motion, revealMillis) {
        if (motion) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(durationMillis = revealMillis, easing = FastOutSlowInEasing))
        } else {
            reveal.snapTo(1f)
        }
    }
    val pulse = if (motion) {
        val transition = rememberInfiniteTransition(label = "sparkline")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
            label = "latestPulse",
        )
        p
    } else {
        1f
    }
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val ratios = samples.map { s ->
            if (s.resolve > 0) (s.hit.toFloat() / s.resolve).coerceIn(0f, 1f) else 0f
        }
        val w = size.width
        val h = size.height
        // Density-aware geometry: every stroke and dot is sized in dp, and the plot keeps a side
        // inset so the first / last dot, the pulse halo and the round line caps are never clipped.
        val inset = 12.dp.toPx()
        val left = inset
        val right = w - inset
        val top = 10.dp.toPx()
        val bottom = h - 3.dp.toPx()
        val gridStroke = 1.dp.toPx()
        drawLine(gridColor, Offset(left, bottom), Offset(right, bottom), strokeWidth = gridStroke * 1.6f, cap = StrokeCap.Round)
        drawLine(gridColor.copy(alpha = 0.5f), Offset(left, top), Offset(right, top), strokeWidth = gridStroke, cap = StrokeCap.Round)
        drawLine(gridColor.copy(alpha = 0.28f), Offset(left, (top + bottom) / 2f), Offset(right, (top + bottom) / 2f), strokeWidth = gridStroke, cap = StrokeCap.Round)
        if (ratios.size < 2) return@Canvas
        val progress = reveal.value
        val grow = 0.55f + 0.45f * progress
        // Small headroom under the top guide leaves space for the dot sitting on a 100% sample.
        val headroom = 3.dp.toPx()
        val stepX = (right - left) / (ratios.size - 1)
        val points = ratios.mapIndexed { index, ratio ->
            Offset(left + index * stepX, bottom - ratio * (bottom - top - headroom) * grow)
        }
        fun yAt(v: Float): Float = v.coerceIn(top, bottom)
        // Smooth cubic curve through every sample (Catmull-Rom style control points), clamped
        // inside the plot so overshoot never dips below the baseline.
        val line = Path()
        val area = Path()
        points.forEachIndexed { i, pt ->
            if (i == 0) {
                line.moveTo(pt.x, pt.y)
                area.moveTo(pt.x, bottom)
                area.lineTo(pt.x, pt.y)
            } else {
                val prev = points[i - 1]
                val prev2 = points.getOrElse(i - 2) { prev }
                val next = points.getOrElse(i + 1) { pt }
                val c1x = prev.x + (pt.x - prev2.x) / 6f
                val c1y = yAt(prev.y + (pt.y - prev2.y) / 6f)
                val c2x = pt.x - (next.x - prev.x) / 6f
                val c2y = yAt(pt.y - (next.y - prev.y) / 6f)
                line.cubicTo(c1x, c1y, c2x, c2y, pt.x, pt.y)
                area.cubicTo(c1x, c1y, c2x, c2y, pt.x, pt.y)
            }
        }
        area.lineTo(points.last().x, bottom)
        area.close()
        val brush = Brush.horizontalGradient(listOf(WcBrandViolet, WcBrandBlue, WcBrandCyan))
        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(WcBrandBlue.copy(alpha = 0.30f * progress), WcBrandCyan.copy(alpha = 0.02f * progress)),
                startY = top,
                endY = bottom,
            ),
        )
        drawPath(
            path = line,
            brush = brush,
            alpha = progress,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )
        val outerDot = 4.6.dp.toPx()
        val innerDot = 3.1.dp.toPx()
        points.forEachIndexed { index, pt ->
            val latest = index == points.lastIndex
            if (latest && pulse < 1f) {
                drawCircle(WcBrandBlue.copy(alpha = 0.35f * (1f - pulse)), radius = outerDot + 6.5.dp.toPx() * pulse, center = pt)
            }
            drawCircle(Color.White, radius = outerDot * progress, center = pt)
            drawCircle(if (latest) WcBrandViolet else WcBrandBlue, radius = innerDot * progress, center = pt)
        }
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

private fun buildReport(
    status: StatusInfo,
    config: BridgeConfig,
    rootOk: Boolean,
    seenCount: Int,
    seenRecords: Int,
    walletVersionName: String?,
): String = buildString {
    appendLine("WalletCanvas diagnostics")
    appendLine("state=${status.state} sites=${status.hookSites} replace=${status.replaceSites} root=$rootOk")
    appendLine("framework=${status.walletVersion} wallet=${walletVersionName ?: "unknown"}")
    appendLine("resolve=${status.resolveCount} hit=${status.hitCount} last=${status.lastResolve}")
    appendLine("cards=${config.cards.size} designs=${config.designs.size} seenCards=$seenCount seenRecords=$seenRecords")
    appendLine("autoImageLoaderHook=${config.autoImageLoaderHook}")
    appendLine("message=${status.message}")
}
