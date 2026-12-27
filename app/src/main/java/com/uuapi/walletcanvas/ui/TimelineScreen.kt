package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Column as FColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.apkuikit.theme.statusColor
import com.uuapi.walletcanvas.core.model.TimelineEvent
import com.uuapi.walletcanvas.core.model.TimelineKind
import com.uuapi.walletcanvas.core.state.StateStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class TimelineStyle(
    val label: String,
    val icon: Int,
    val level: StatusLevel,
)

private fun styleOf(kind: TimelineKind): TimelineStyle = when (kind) {
    TimelineKind.APPLY -> TimelineStyle("换肤", R.drawable.ic_ui_palette, StatusLevel.OK)
    TimelineKind.RESTORE -> TimelineStyle("还原", R.drawable.ic_ui_refresh, StatusLevel.INFO)
    TimelineKind.DETECT -> TimelineStyle("识别", R.drawable.ic_ui_search, StatusLevel.INFO)
    TimelineKind.STATUS -> TimelineStyle("状态", R.drawable.ic_ui_report, StatusLevel.UNKNOWN)
    TimelineKind.BACKUP -> TimelineStyle("备份", R.drawable.ic_ui_download, StatusLevel.INFO)
    TimelineKind.HOOK -> TimelineStyle("适配", R.drawable.ic_ui_code, StatusLevel.WARN)
}

private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")

/** Replaces raw content hashes with a short reference and keeps very long details (JSON snapshots) readable. */
internal fun summarizeEventDetail(detail: String): String {
    val shortened = SHA256_PATTERN.replace(detail) { it.value.take(10) + "…" }
    val compact = shortened.replace(Regex("\\s*\\n\\s*"), " · ").replace(Regex("\\s{2,}"), " ").trim()
    return if (compact.length > 180) compact.take(180) + "…" else compact
}

fun LazyListScope.TimelineScreen(stateStore: StateStore, revision: Int, onRefresh: () -> Unit) {
    // Formatting is delegated to non-composable helpers to avoid non-observable locale reads.
    val events = stateStore.events()
    item(key = "timeline-header") {
        var confirmClear by remember { mutableStateOf(false) }
        WcPageTitle("时间线", "记录换肤、还原与状态变更")
        Spacer(Modifier.height(12.dp))
        val latest = events.firstOrNull()
        WcHero(
            eyebrow = if (events.isEmpty()) "暂无记录" else "共 ${events.size} 条记录",
            headline = latest?.title ?: "还没有时间线记录",
            message = if (latest != null) {
                "最近一次 · ${formatEventDateTime(latest.id)}"
            } else {
                "在「卡片」页套用一次设计或执行自愈巡检后，事件会自动记录在这里"
            },
            level = if (events.isEmpty()) StatusLevel.UNKNOWN else StatusLevel.INFO,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_ui_delete,
                title = "清空本地时间线",
                summary = "仅清除本应用记录，不影响卡面设计",
                onClick = { confirmClear = true },
            )
        }
        Spacer(Modifier.height(4.dp))
        if (confirmClear) {
            ConfirmDialog(
                visible = true,
                title = "清空本地时间线？",
                message = "将删除本应用记录的全部时间线事件（共 ${events.size} 条），不影响卡面设计与卡面映射；此操作不可撤销。",
                confirmLabel = "清空",
                dismissLabel = "取消",
                destructive = true,
                onConfirm = {
                    confirmClear = false
                    stateStore.clearTimeline()
                    onRefresh()
                },
                onDismiss = { confirmClear = false },
            )
        }
    }

    if (events.isEmpty()) {
        item(key = "timeline-empty") {
            GroupCard(Modifier.padding(top = 12.dp)) {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(20.dp)) {
                    ApkUiKitText("暂无事件", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(4.dp))
                    ApkUiKitText("套用设计、还原卡面、运行自愈巡检或导出配置后，这里会按天分组显示记录。", role = ApkUiTextRole.Note)
                }
            }
        }
    } else {
        val today = startOfDay(System.currentTimeMillis())
        val yesterday = today - 24L * 60 * 60 * 1000
        val grouped = events.groupBy { event ->
            val day = startOfDay(event.id)
            when (day) {
                today -> "今天"
                yesterday -> "昨天"
                else -> formatEventDay(day)
            }
        }
        grouped.forEach { (dayLabel, dayEvents) ->
            item(key = "timeline-day-$dayLabel") { SectionHeader(dayLabel) }
            items(dayEvents, key = { "timeline-${it.id}-${it.kind.name}" }) { event ->
                EventCard(event, modifier = Modifier.wcAnimateItem(this))
            }
        }
    }
    item(key = "timeline-footer") { Spacer(Modifier.height(104.dp)) }
}

@Composable
private fun EventCard(event: TimelineEvent, modifier: Modifier = Modifier) {
    val style = styleOf(event.kind)
    val scheme = MaterialTheme.colorScheme
    val tone: Color = when (style.level) {
        StatusLevel.OK -> statusColor(StatusLevel.OK)
        StatusLevel.WARN -> statusColor(StatusLevel.WARN)
        else -> scheme.primary
    }
    GroupCard(modifier.padding(bottom = 10.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                WcIconBadge(icon = style.icon, tint = tone, size = 38.dp, iconSize = 20.dp)
                Spacer(Modifier.width(12.dp))
                FColumn(Modifier.weight(1f)) {
                    ApkUiKitText(event.title, role = ApkUiTextRole.ActionLabel, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(2.dp))
                    ApkUiKitText(formatEventTime(event.id), role = ApkUiTextRole.Note)
                }
                Spacer(Modifier.width(8.dp))
                StatusTag(style.label, style.level)
            }
            if (event.detail.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                ApkUiKitText(
                    summarizeEventDetail(event.detail),
                    role = ApkUiTextRole.Note,
                    modifier = Modifier.padding(start = 50.dp),
                )
            }
        }
    }
}

private fun startOfDay(timestamp: Long): Long = Calendar.getInstance().apply {
    timeInMillis = timestamp
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun formatEventTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

private fun formatEventDateTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun formatEventDay(dayStart: Long): String =
    SimpleDateFormat("M月d日 EEEE", Locale.getDefault()).format(Date(dayStart))
