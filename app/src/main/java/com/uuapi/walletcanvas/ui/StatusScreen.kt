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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.motion.AuroraBackground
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

        Spacer(Modifier.height(16.dp))
        TopBarTitle("WalletCanvas", "Google Wallet 卡面自定义 · libxposed API 102")
        Spacer(Modifier.height(8.dp))
        SettingsActionRow(
            icon = R.drawable.ic_wc_refresh,
            title = "重新检测",
            summary = "读取最新 Hook 状态与已识别卡面",
            onClick = onRefresh,
        )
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
            status.state == "unconfigured" -> "尚未配置卡面入口，请在 M0 探针填写位点或开启自动探测"
            status.state == "loading" -> "正在定位 Wallet 卡面入口"
            status.state == "failed" -> "未能挂载卡面入口，请检查 M0 位点配置"
            else -> "尚未收到 Hook 进程状态，请打开一次 Google Wallet"
        }

        Box(Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(24.dp))) {
            AuroraBackground(Modifier.fillMaxWidth())
            Box(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.32f)).padding(20.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    StatusTag(text = "运行诊断", level = level)
                    Spacer(Modifier.height(10.dp))
                    Text(conclusion, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    ApkUiKitText(
                        status.message.ifBlank { "等待 Wallet 进程回报状态" },
                        role = ApkUiTextRole.Note,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("ROOT", if (rootOk) "可用" else "不可用", rootOk, Modifier.weight(1f))
            MetricTile("卡面入口", "${status.replaceSites}", status.replaceSites > 0, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("已套卡面", "$activeCount", activeCount > 0, Modifier.weight(1f))
            MetricTile("已识别 URL", "$seenCount", seenCount > 0, Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))

        SectionHeader("检查项")
        GroupCard {
            CheckRow("Root 权限", rootOk, "App 侧写入共享桥与停止 Wallet 所必需")
            RowDivider()
            CheckRow("LSPosed 注入", status.state != "idle", status.message.ifBlank { "打开一次 Google Wallet 后自动回报" })
            RowDivider()
            CheckRow(
                "卡面入口",
                status.replaceSites > 0,
                when {
                    status.replaceSites > 0 ->
                        "已挂载 ${status.replaceSites} 个可替换位点" +
                            if (status.hookSites > status.replaceSites) " · ${status.hookSites - status.replaceSites} 个观察位点" else ""
                    status.state == "observing" -> "仅挂载观察位点，只记录 URL，不会替换卡面"
                    status.state == "unconfigured" -> "尚未配置：请在 M0 探针填写 hookSignatures，或开启自动探测"
                    else -> "M0 探针填写 hookSignatures 后生效"
                },
            )
            RowDivider()
            CheckRow(
                "替换命中",
                status.hitCount > 0,
                "解析 ${status.resolveCount} 次 · 命中 ${status.hitCount} 次" +
                    if (status.lastResolve.isNotBlank()) " · 最近 ${status.lastResolve.take(48)}" else "",
            )
            RowDivider()
            CheckRow(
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
        Spacer(Modifier.height(16.dp))

        if (snap.hitSamples.size >= 2) {
            SectionHeader("命中趋势（最近 ${snap.hitSamples.size} 次采样）")
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    HitSparkline(samples = snap.hitSamples)
                    Spacer(Modifier.height(6.dp))
                    val last = snap.hitSamples.last()
                    val ratio = if (last.resolve > 0) last.hit * 100 / last.resolve else 0
                    ApkUiKitText("累计解析 ${last.resolve} · 命中 ${last.hit} · 命中率 $ratio%", role = ApkUiTextRole.Note)
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (status.suggestedSites.isNotEmpty()) {
            SectionHeader("推荐位点（来自自动位点调用栈）")
            GroupCard {
                status.suggestedSites.forEachIndexed { index, site ->
                    if (index > 0) RowDivider()
                    SettingsActionRow(
                        icon = R.drawable.ic_wc_add,
                        title = "采用 ${site.className.substringAfterLast('.')}#${site.methodName}",
                        summary = "(${site.parameterTypes.joinToString(",")}) · urlArgIndex=${site.urlArgIndex}",
                        onClick = { runAction { coordinator.addHookSignatures(listOf(site)) } },
                    )
                }
                RowDivider()
                SettingsActionRow(
                    icon = R.drawable.ic_wc_backup,
                    title = "全部采用（${status.suggestedSites.size} 个）",
                    summary = "写入 hookSignatures 并停止 Wallet，重新打开后生效；之后可关闭自动探测开关",
                    onClick = { runAction { coordinator.addHookSignatures(status.suggestedSites) } },
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        SectionHeader("反馈")
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_wc_share,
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
                icon = R.drawable.ic_wc_share,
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
                icon = R.drawable.ic_wc_edit,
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
                icon = R.drawable.ic_wc_tune,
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
                icon = R.drawable.ic_wc_search,
                title = "配置 Hook 位点",
                summary = "M0 探针：为当前 Wallet 版本填写卡面 URL 入口",
                onClick = onOpenHookSettings,
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_wc_info,
                title = "最近状态更新",
                summary = if (status.lastUpdate > 0) {
                    formatTime(status.lastUpdate)
                } else "暂无",
                onClick = onRefresh,
            )
            RowDivider()
            SettingsActionRow(
                icon = R.drawable.ic_wc_refresh,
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
                icon = R.drawable.ic_wc_delete,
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
        Spacer(Modifier.height(96.dp))
    }
}

/** Mini line chart of hit ratio (hit / resolve) over the recorded samples. */
@Composable
private fun HitSparkline(samples: List<HitSample>) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
        val ratios = samples.map { s ->
            if (s.resolve > 0) (s.hit.toFloat() / s.resolve).coerceIn(0f, 1f) else 0f
        }
        val w = size.width
        val h = size.height
        drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 1.5f)
        if (ratios.size < 2) return@Canvas
        val stepX = w / (ratios.size - 1)
        val path = Path()
        ratios.forEachIndexed { index, ratio ->
            val x = index * stepX
            val y = h - ratio * (h - 8f) - 4f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
        ratios.forEachIndexed { index, ratio ->
            val x = index * stepX
            val y = h - ratio * (h - 8f) - 4f
            drawCircle(lineColor, radius = 3.5f, center = Offset(x, y))
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, ok: Boolean, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
    ) {
        Column {
            ApkUiKitText(label, role = ApkUiTextRole.Note)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            StatusTag(if (ok) "正常" else "待处理", if (ok) StatusLevel.OK else StatusLevel.WARN)
        }
    }
}

@Composable
private fun CheckRow(title: String, ok: Boolean, detail: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            ApkUiKitText(title, role = ApkUiTextRole.ActionLabel)
            Spacer(Modifier.height(2.dp))
            ApkUiKitText(detail, role = ApkUiTextRole.Note)
        }
        Spacer(Modifier.size(8.dp))
        StatusTag(if (ok) "通过" else "未通过", if (ok) StatusLevel.OK else StatusLevel.WARN)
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
