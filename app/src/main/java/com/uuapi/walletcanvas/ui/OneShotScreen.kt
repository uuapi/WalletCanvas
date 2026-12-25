package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.ToastHostState
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.oneshot.OneShotExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class OneShotData(val seen: List<SeenEntry>, val config: BridgeConfig)

/** UI entry for the temporary-root OneShot exporter (in-place Glide cache overwrite). */
@Composable
fun OneShotScreen(
    bridge: BridgeStore,
    toast: ToastHostState,
    onDismiss: () -> Unit,
) {
    val snapshot by rememberLoaded(Unit) {
        OneShotData(bridge.readSeen().distinctBy { it.sha256 }, bridge.readConfig())
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    StyleBottomSheet(title = "单次写入缓存（OneShot）", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            ApkUiKitText(
                "临时 root 兼容出口：直接覆写该卡在 Wallet 的 Glide 缓存文件（保留 inode / 权限 / SELinux），首次覆写前把原图备份到 /data/adb/walletcanvas/originals。主路径不需要使用。",
                role = ApkUiTextRole.Note,
            )
            Spacer(Modifier.height(12.dp))
            val snap = snapshot
            if (snap == null) {
                ApkUiKitText("正在读取…", role = ApkUiTextRole.Note)
            } else if (snap.seen.isEmpty()) {
                ApkUiKitText("还没有识别到卡片", role = ApkUiTextRole.Note)
            } else {
                snap.seen.forEach { entry ->
                    val designId = snap.config.cards[entry.sha256]?.listDesignId
                        ?: ArtworkCoordinator.BUILTIN_FALLBACK_ID.takeIf { snap.config.designs.containsKey(it) }
                        ?: snap.config.designs.keys.firstOrNull { it.startsWith("builtin_") }
                    val spec = designId?.let { snap.config.designs[it] }
                    Button(
                        onClick = {
                            if (busy || spec == null) return@Button
                            busy = true
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val bitmap = ArtworkComposer.composeCard(spec, entry.sha256)
                                        OneShotExporter().export(entry.url, bitmap)
                                    }.getOrDefault(false)
                                }
                                busy = false
                                if (ok) toast.success("已写入缓存：${entry.label}")
                                else toast.error("写入失败（缓存文件不存在或权限不足）")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("${entry.label} · ${spec?.name ?: "无可用设计"}")
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
