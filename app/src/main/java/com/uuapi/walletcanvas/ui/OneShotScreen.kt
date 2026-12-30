package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.oneshot.OneShotExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class OneShotData(
    val seen: List<SeenEntry>,
    val config: BridgeConfig,
    val configHealthy: Boolean,
    val seenHealthy: Boolean,
)

/** UI entry for the temporary-root OneShot exporter (in-place Glide cache overwrite). */
@Composable
fun OneShotScreen(
    bridge: BridgeStore,
    toast: ToastHostState,
    onDismiss: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    val snapshot by rememberLoaded(reload) {
        bridge.readUiSnapshot(includeSeen = true).let {
            OneShotData(
                seen = it.seen.orEmpty().distinctBy { entry -> entry.sha256 },
                config = it.config,
                configHealthy = it.configHealthy,
                seenHealthy = it.seenHealthy,
            )
        }
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    StyleBottomSheet(title = "单次写入（OneShot）", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            val snap = snapshot
            val configFailed = snap != null && !snap.configHealthy
            val seenEmptyFailure = snap != null && snap.configHealthy && !snap.seenHealthy && snap.seen.isEmpty()
            WcHero(
                eyebrow = if (configFailed || seenEmptyFailure) "读取失败" else "兼容出口",
                headline = when {
                    configFailed -> "暂时读不到卡片与设计"
                    seenEmptyFailure -> "暂时读不到已识别记录"
                    else -> "临时 root 兼容写入"
                },
                message = when {
                    configFailed -> "请检查 root 权限后重试；已有的配置没有被改动"
                    seenEmptyFailure -> "请检查 root 权限后重试；已有的识别记录不会丢失"
                    else -> "把这张卡的换肤结果直接写入 Wallet 的图片缓存；首次写入前会备份原图，可随时还原。仅作临时 root 兼容用途，日常换肤不需要使用。"
                },
                level = StatusLevel.INFO,
            )
            Spacer(Modifier.height(14.dp))
            if (snap == null) {
                ApkUiKitText("正在读取…", role = ApkUiTextRole.Note)
            } else if (configFailed || seenEmptyFailure) {
                WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText(
                            if (configFailed) "读取卡面配置失败" else "读取已识别记录失败",
                            role = ApkUiTextRole.ActionLabel,
                        )
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText(
                            if (configFailed) "暂时无法预览或写入；已有配置没有被改动，请检查 root 权限后重新读取"
                            else "请检查 root 权限后重新读取；已有的识别记录不会丢失",
                            role = ApkUiTextRole.Note,
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleButton(
                            text = "重新读取",
                            icon = R.drawable.ic_ui_refresh,
                            onClick = { reload++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else if (snap.seen.isEmpty()) {
                WcPanel {
                    Column(Modifier.fillMaxWidth()) {
                        ApkUiKitText("还没有识别到卡片", role = ApkUiTextRole.ActionLabel)
                        Spacer(Modifier.height(2.dp))
                        ApkUiKitText("请先打开一次 Google Wallet 浏览卡片", role = ApkUiTextRole.Note)
                    }
                }
            } else {
                if (!snap.seenHealthy) {
                    WcPanel(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(14.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            ApkUiKitText("已识别记录有部分内容无法读取", role = ApkUiTextRole.ActionLabel)
                            Spacer(Modifier.height(2.dp))
                            ApkUiKitText(
                                "下面的列表可能不完整；已有记录没有被改动，请检查 root 权限后重新读取",
                                role = ApkUiTextRole.Note,
                            )
                            Spacer(Modifier.height(10.dp))
                            StyleButton(
                                text = "重新读取",
                                icon = R.drawable.ic_ui_refresh,
                                onClick = { reload++ },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                snap.seen.forEach { entry ->
                    // Older builds stored mappings under the raw URL hash; keep using whichever
                    // key actually exists so OneShot does not miss legacy mappings.
                    val cardKey = resolveCardMappingKey(snap.config, entry)
                    val designId = snap.config.cards[cardKey]?.listDesignId
                        ?: ArtworkCoordinator.BUILTIN_FALLBACK_ID.takeIf { snap.config.designs.containsKey(it) }
                        ?: snap.config.designs.keys.firstOrNull { it.startsWith("builtin_") }
                    val spec = designId?.let { snap.config.designs[it] }
                    WcPanel(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(14.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                WcCardArt(
                                    spec = spec,
                                    cardKey = cardKey,
                                    modifier = Modifier.width(84.dp),
                                    originalUrl = entry.url,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    ApkUiKitText(
                                        entry.label,
                                        role = ApkUiTextRole.ActionLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    ApkUiKitText(
                                        spec?.name ?: "无可用设计",
                                        role = ApkUiTextRole.Note,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            StyleButton(
                                text = "写入 Wallet 缓存",
                                icon = R.drawable.ic_ui_download,
                                primary = true,
                                enabled = spec != null && !busy,
                                loading = busy,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (busy || spec == null) return@StyleButton
                                    busy = true
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val bitmap = ArtworkComposer.composeCard(spec, cardKey)
                                                OneShotExporter().export(entry.url, bitmap)
                                            }.getOrDefault(false)
                                        }
                                        busy = false
                                        if (ok) toast.success("已写入缓存：${entry.label}")
                                        else toast.error("写入失败：未找到 Wallet 缓存图片，或权限不足")
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}