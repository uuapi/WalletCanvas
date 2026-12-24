package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore

fun LazyListScope.CardsScreen(
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    revision: Int,
    onRefresh: () -> Unit,
    toast: ToastHostState,
) {
    item(key = "cards") {
        val seen = remember(revision) { bridge.readSeen().dedupByKey() }
        val config = remember(revision) { bridge.readConfig() }
        var selectedCard by remember { mutableStateOf<SeenEntry?>(null) }

        Spacer(Modifier.height(16.dp))
        TopBarTitle("卡片", "从 Google Wallet 识别到 ${seen.size} 张卡面")
        Spacer(Modifier.height(8.dp))
        SettingsActionRow(
            icon = android.R.drawable.ic_menu_rotate,
            title = "重新扫描",
            summary = "重新读取卡面 URL 与映射状态",
            onClick = onRefresh,
        )
        Spacer(Modifier.height(12.dp))

        GroupCard {
            SettingsActionRow(
                icon = android.R.drawable.ic_menu_gallery,
                title = "批量套用内置设计",
                summary = "将同一套 Zeta 设计应用到全部已识别卡片",
                onClick = {
                    var ok = 0
                    seen.forEach { entry ->
                        val designId = ensureTemplateDesign(bridge, "violet")
                        if (coordinator.apply(entry.sha256, designId, slot = "list").ok) ok++
                    }
                    toast.success("已批量套用 $ok 张卡片")
                    onRefresh()
                },
            )
            RowDivider()
            SettingsActionRow(
                icon = android.R.drawable.ic_lock_idle_lock,
                title = "一键隐私素卡",
                summary = "全局切换无徽标、无卡名的统一素卡，再点恢复",
                onClick = {
                    val next = if (config.globalMode == "privacy") "normal" else "privacy"
                    val r = coordinator.setGlobalMode(next)
                    if (r.ok) toast.success(if (next == "privacy") "已开启隐私素卡" else "已恢复原卡面")
                    else toast.error(r.message)
                    onRefresh()
                },
            )
        }
        Spacer(Modifier.height(16.dp))

        SectionHeader("已识别卡片")
        if (seen.isEmpty()) {
            GroupCard {
                GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                    ApkUiKitText("还没有识别到卡片", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(4.dp))
                    ApkUiKitText("请先打开一次 Google Wallet 浏览卡片，或检查 Hook 状态与位点配置", role = ApkUiTextRole.Note)
                }
            }
        } else {
            seen.forEach { entry ->
                val card = config.cards[entry.sha256]
                GroupCard {
                    GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            ApkUiKitText(
                                entry.label,
                                role = ApkUiTextRole.ActionLabel,
                                modifier = Modifier.weight(1f),
                            )
                            StatusTag(
                                text = if (card?.enabled == true) "已换肤" else "原图",
                                level = if (card?.enabled == true) StatusLevel.OK else StatusLevel.INFO,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("${entry.sha256.take(12)}… · ${entry.context}", role = ApkUiTextRole.Note)
                    }
                    RowDivider()
                    GroupBlock(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StyleButton(
                                text = "选择卡面",
                                onClick = { selectedCard = entry },
                                modifier = Modifier.weight(1f),
                            )
                            if (card?.enabled == true) {
                                OutlinedButton(
                                    onClick = {
                                        val r = coordinator.restore(entry.sha256)
                                        if (r.ok) toast.success("已还原原图") else toast.error(r.message)
                                        onRefresh()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text("还原") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(86.dp))

        selectedCard?.let { card ->
            StyleBottomSheet(title = "为 ${card.label} 选择卡面", onDismissRequest = { selectedCard = null }) {
                ApkUiKitText("内置 Zeta 设计", role = ApkUiTextRole.Note)
                Spacer(Modifier.height(8.dp))
                DesignCatalog.ids.forEach { templateId ->
                    Button(
                        onClick = {
                            val designId = ensureTemplateDesign(bridge, templateId)
                            val r = coordinator.apply(card.sha256, designId, slot = "list")
                            if (r.ok) toast.success("已应用 $templateId") else toast.error(r.message)
                            selectedCard = null
                            onRefresh()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(templateId.replaceFirstChar { it.uppercase() }) }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private fun ensureTemplateDesign(bridge: BridgeStore, templateId: String): String {
    val id = "builtin_$templateId"
    val config = bridge.readConfig()
    if (config.designs.containsKey(id)) return id
    val spec = DesignSpec(
        id = id,
        name = templateId.replaceFirstChar { it.uppercase() },
        templateId = templateId,
        sourcePath = null,
    )
    bridge.writeConfig(config.copy(designs = config.designs + (id to spec)))
    return id
}

private fun List<SeenEntry>.dedupByKey(): List<SeenEntry> =
    distinctBy { it.sha256 }.sortedByDescending { it.seenAt }
