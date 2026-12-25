package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.core.model.TimelineEvent
import com.uuapi.walletcanvas.core.state.StateStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun LazyListScope.TimelineScreen(stateStore: StateStore, revision: Int, onRefresh: () -> Unit) {
    item(key = "timeline") {
        val events = stateStore.events()
        // Formatting is delegated to a non-composable helper to avoid non-observable locale reads.

        Spacer(Modifier.height(16.dp))
        TopBarTitle("时间线", "记录换肤、还原、探测与状态变更")
        Spacer(Modifier.height(12.dp))
        GroupCard {
            SettingsActionRow(
                icon = R.drawable.ic_wc_delete,
                title = "清空本地时间线",
                summary = "仅清除本应用记录，不影响卡面设计",
                onClick = {
                    stateStore.clearTimeline()
                    onRefresh()
                },
            )
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("最近事件（${events.size}）")
        if (events.isEmpty()) {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(18.dp)) {
                    ApkUiKitText("暂无事件，应用一次设计后会自动记录", role = ApkUiTextRole.Note)
                }
            }
        } else {
            events.forEach { event ->
                EventCard(event)
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun EventCard(event: TimelineEvent) {
    GroupCard {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ApkUiKitText(event.title, role = ApkUiTextRole.ActionLabel, modifier = Modifier.weight(1f))
                StatusTag(event.kind.name, StatusLevel.INFO)
            }
            if (event.detail.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                ApkUiKitText(event.detail, role = ApkUiTextRole.Note)
            }
            Spacer(Modifier.height(4.dp))
            ApkUiKitText(formatEventTime(event.id), role = ApkUiTextRole.Note)
        }
    }
}

private fun formatEventTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
