package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import android.content.Intent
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
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.ToastHostState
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
    val rootOk: Boolean,
    val seenCount: Int,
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
    val status = bridge.readStatus()
    val config = bridge.readConfig()
    val rootOk = RootShell.hasRoot()
    val seen = bridge.readSeen()
    val walletVersionName = runCatching {
        context.packageManager.getPackageInfo(RootShell.WALLET_PACKAGE, 0).versionName
    }.getOrNull()
    val previous = stateStore.activeWalletVersion
    if (status.state == "active" && !walletVersionName.isNullOrBlank()) {
        stateStore.activeWalletVersion = walletVersionName
    }
    val updateWarning = !walletVersionName.isNullOrBlank() &&
        previous != null && previous != walletVersionName && status.hookSites == 0
    stateStore.addHitSample(status.resolveCount, status.hitCount)
    return StatusSnapshot(
        status, config, rootOk, seen.size, walletVersionName, previous, updateWarning,
        stateStore.hitSamples(),
    )
}

fun LazyListScope.StatusScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    revision: Int,
    onRefresh: () -> Unit,
    toast: ToastHostState,
    onOpenHookSettings: () -> Unit,
) {
    item(key = "status") {
        val context = androidx.compose.ui.platform.LocalContext.current
        val snapshot by rememberLoaded(revision) { loadStatusSnapshot(bridge, stateStore, context) }
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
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

        WcPageTitle("WalletCanvas", "Google Wallet 卡面自定义 · libxposed API 102")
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
            snap.walletUpdateWarning -> StatusLevel.WARN
            status.state == "active" && status.replaceSites > 0 -> StatusLevel.OK
            status.state == "active" || status.state == "loading" -> StatusLevel.INFO
            else -> StatusLevel.WARN
        }
        val conclusion = when {
            snap.walletUpdateWarning ->
                "Google Wallet 已更新（${snap.previousWalletVersion} → ${snap.walletVersionName}），请重新配置位点"
            status.state == "active" && status.replaceSites > 0 -> "Hook 已挂载，卡面替换生效中"
            status.state == "active" -> "已挂载 Hook，但没有可替换卡面的入口"
            status.state == "observing" -> "仅挂载了观察位点：只记录 URL，尚未替换卡面"
            status.state == "unconfigured" -> "尚未配置卡面入口，请开启自动探测或手动填写位点"
            status.state == "loading" -> "正在定位 Wallet 卡面入口"
            status.state == "failed" -> "未能挂载卡面入口，请检查卡面入口位点"
            else -> "尚未收到 Hook 进程状态，请打开一次 Google Wallet"
        }

        WcHero(
            eyebrow = "运行诊断",
            headline = conclusion,
            message = status.message.ifBlank { "等待 Wallet 进程回报状态" },
            level = level,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStat("${status.resolveCount}", "次解析")
                HeroStat("${status.hitCount}", "次命中")
                HeroStat("${status.hookSites}", "个挂载点")
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WcMetricTile(
                icon = R.drawable.ic_ui_verified,
                label = "Root 权限",
                value = if (rootOk) "可用" else "不可用",
                statusText = if (rootOk) "正常" else "待处理",
                level = if (rootOk) StatusLevel.OK else StatusLevel.WARN,
                caption = "写入共享桥与停止 Wallet",
                modifier = Modifier.weight(1f),
            )
            WcMetricTile(
                icon = R.drawable.ic_ui_code,
                label = "卡面入口",
                value = "${status.replaceSites}",
                statusText = if (status.replaceSites > 0) "就绪" else "待处理",
                level = if (status.replaceSites > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = if (status.hookSites > status.replaceSites) {
                    "${status.hookSites - status.replaceSites} 个观察位点"
                } else {
                    "可替换卡面的位点"
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WcMetricTile(
                icon = R.drawable.ic_ui_palette,
                label = "已套卡面",
                value = "$activeCount",
                statusText = if (activeCount > 0) "生效中" else "未套用",
                level = if (activeCount > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = "已启用映射的卡片",
                modifier = Modifier.weight(1f),
            )
            WcMetricTile(
                icon = R.drawable.ic_ui_search,
                label = "已识别 URL",
                value = "$seenCount",
                statusText = if (seenCount > 0) "正常" else "待处理",
                level = if (seenCount > 0) StatusLevel.OK else StatusLevel.WARN,
                caption = "来自 Wallet 卡面加载",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))

        SectionHeader("检查项")
        GroupCard {
            WcCheckRow("Root 权限", rootOk, "App 侧写入共享桥与停止 Wallet 所必需")
            RowDivider()
            WcCheckRow("LSPosed 注入", status.state != "idle", status.message.ifBlank { "打开一次 Google Wallet 后自动回报" })
            RowDivider()
            WcCheckRow(
                "卡面入口",
                status.replaceSites > 0,
                when {
                    status.replaceSites > 0 ->
                        "已挂载 ${status.replaceSites} 个可替换位点" +
                            (if (status.autoSites.isNotEmpty()) " · 自动探测 ${status.autoSites.size} 个" else "") +
                            if (status.hookSites > status.replaceSites) " · ${status.hookSites - status.replaceSites} 个观察位点" else ""
                    status.state == "observing" -> "仅挂载观察位点，只记录 URL，不会替换卡面"
                    status.state == "unconfigured" -> "尚未配置：在设置中开启自动探测，或手动填写 hookSignatures"
                    else -> "打开一次 Google Wallet 后自动探测；也可手动填写"
                },
            )
            RowDivider()
            WcCheckRow(
                "替换命中",
                status.hitCount > 0,
                "解析 ${status.resolveCount} 次 · 命中 ${status.hitCount} 次" +
                    if (status.lastResolve.isNotBlank()) " · 最近 ${status.lastResolve.take(48)}" else "",
            )
            RowDivider()
            WcCheckRow(
                "Wallet 版本",
                !snap.walletUpdateWarning,
                when {
                    snap.walletUpdateWarning ->
                        "已从 ${snap.previousWalletVersion} 更新到 ${snap.walletVersionName}，旧位点可能失效"
                    !snap.walletVersionName.isNullOrBlank() -> "已安装 ${snap.walletVersionName}"
                    status.walletVersion.isNotBlank() -> status.walletVersion
                    else -> "未知"
                },
            )
        }

        if (snap.hitSamples.size >= 2) {
            SectionHeader("命中趋势（最近 ${snap.hitSamples.size} 次采样）")
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    HitSparkline(samples = snap.hitSamples)
                    Spacer(Modifier.height(8.dp))
                    val last = snap.hitSamples.last()
                    val ratio = if (last.resolve > 0) last.hit * 100 / last.resolve else 0
                    ApkUiKitText("累计解析 ${last.resolve} · 命中 ${last.hit} · 命中率 $ratio%", role = ApkUiTextRole.Note)
                }
            }
        }

        if (status.suggestedSites.isNotEmpty()) {
            SectionHeader("推荐位点（来自自动位点调用栈）")
            GroupCard {
                status.suggestedSites.forEachIndexed { index, site ->
                    if (index > 0) RowDivider()
                    SettingsActionRow(
                        icon = R.drawable.ic_ui_add,
                        title = "采用 ${site.className.substringAfterLast('.')}#${site.methodName}",
                        summary = "(${site.parameterTypes.joinToString(",")}) · urlArgIndex=${site.urlArgIndex}",
                        onClick = { runAction { coordinator.addHookSignatures(listOf(site)) } },
                    )
                }
                RowDivider()
                SettingsActionRow(
                    icon = R.drawable.ic_ui_select_all,
                    title = "全部采用（${status.suggestedSites.size} 个）",
                    summary = "写入 hookSignatures 并停止 Wallet，重新打开后生效；之后可关闭自动探测开关",
                    onClick = { runAction { coordinator.addHookSignatures(status.suggestedSites) } },
                )
            }
        }

        SectionHeader("快捷操作")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_refresh,
                title = "重新检测",
                summary = "读取最新 Hook 状态与已识别卡面",
                onClick = onRefresh,
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_ui_code,
                title = "配置 Hook 位点",
                summary = "查看自动探测到的位点，或手动补充位点（兜底）",
                onClick = onOpenHookSettings,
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
                title = "清空已识别 URL",
                summary = "清空 seen.json，重新打开 Wallet 浏览卡片可重新识别",
                onClick = {
                    runAction {
                        val ok = bridge.clearSeen()
                        ApplyResult(ok, if (ok) "已清空已识别 URL" else "清空失败，请检查 root 权限")
                    }
                },
            )
        }

        SectionHeader("诊断与修复")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_report,
                title = "记录诊断报告",
                summary = "含 root / Hook 状态 / 挂载点 / 最近卡面数量（已脱敏）",
                onClick = {
                    val report = buildReport(status, config, rootOk, seenCount, snap.walletVersionName)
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
                    val report = buildReport(status, config, rootOk, seenCount, snap.walletVersionName)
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
                    val report = buildReport(status, config, rootOk, seenCount, snap.walletVersionName)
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
                title = "一键修复（巡检 + 清空 URL + 停止 Wallet）",
                summary = "重新生成缺失卡面图片、清空已识别 URL 并停止 Wallet，重新打开后生效",
                onClick = {
                    runAction {
                        val heal = coordinator.selfHeal()
                        val cleared = bridge.clearSeen()
                        RootShell.forceStopWallet()
                        ApplyResult(
                            true,
                            "巡检：${heal.message}；清空 URL：${if (cleared) "成功" else "失败"}；已停止 Wallet，重新打开后生效",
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
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.86f))
    }
}

/** Mini area chart of hit ratio (hit / resolve) over the recorded samples, drawn in brand colours. */
@Composable
private fun HitSparkline(samples: List<HitSample>) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(92.dp)) {
        val ratios = samples.map { s ->
            if (s.resolve > 0) (s.hit.toFloat() / s.resolve).coerceIn(0f, 1f) else 0f
        }
        val w = size.width
        val h = size.height
        val top = 8f
        val bottom = h - 2f
        drawLine(gridColor, Offset(0f, bottom), Offset(w, bottom), strokeWidth = 1.5f)
        drawLine(gridColor.copy(alpha = 0.5f), Offset(0f, top), Offset(w, top), strokeWidth = 1f)
        if (ratios.size < 2) return@Canvas
        val stepX = w / (ratios.size - 1)
        val line = Path()
        val area = Path()
        ratios.forEachIndexed { index, ratio ->
            val x = index * stepX
            val y = bottom - ratio * (bottom - top)
            if (index == 0) {
                line.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
            } else {
                line.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(w, bottom)
        area.close()
        val brush = Brush.horizontalGradient(listOf(WcBrandViolet, WcBrandBlue, WcBrandCyan))
        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(WcBrandBlue.copy(alpha = 0.30f), WcBrandCyan.copy(alpha = 0.02f)),
                startY = top,
                endY = bottom,
            ),
        )
        drawPath(path = line, brush = brush, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
        ratios.forEachIndexed { index, ratio ->
            val x = index * stepX
            val y = bottom - ratio * (bottom - top)
            drawCircle(Color.White, radius = 4.4f, center = Offset(x, y))
            drawCircle(WcBrandBlue, radius = 3.0f, center = Offset(x, y))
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
    walletVersionName: String?,
): String = buildString {
    appendLine("WalletCanvas diagnostics")
    appendLine("state=${status.state} sites=${status.hookSites} replace=${status.replaceSites} root=$rootOk")
    appendLine("framework=${status.walletVersion} wallet=${walletVersionName ?: "unknown"}")
    appendLine("resolve=${status.resolveCount} hit=${status.hitCount} last=${status.lastResolve}")
    appendLine("cards=${config.cards.size} designs=${config.designs.size} seen=$seenCount")
    appendLine("autoImageLoaderHook=${config.autoImageLoaderHook}")
    appendLine("message=${status.message}")
}
