package com.uuapi.walletcanvas.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.theme.ApkUiKitTheme
import com.uuapi.apkuikit.FloatingCapsuleBar
import com.uuapi.apkuikit.FloatingNavItem
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.ToastHost
import com.uuapi.apkuikit.isRealTimeBlurAvailable
import com.uuapi.apkuikit.liquefiableBackdrop
import com.uuapi.apkuikit.rememberBottomBarVisibility
import com.uuapi.apkuikit.rememberGlassLiquidState
import com.uuapi.apkuikit.rememberToastHostState
import com.uuapi.apkuikit.theme.AppearanceSettings
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val stateStore = StateStore(this)
        val prefs = AppearancePrefs(this)
        val bridge = BridgeStore(BridgeStore.RootFs())
        val coordinator = ArtworkCoordinator(bridge, stateStore)
        setContent {
            var appearance by rememberSaveable { mutableStateOf(prefs.load()) }
            WalletCanvasRoot(appearance, onAppearanceChange = {
                appearance = it
                prefs.save(it)
            }, bridge, coordinator, stateStore, prefs)
        }
    }
}

@Composable
private fun WalletCanvasRoot(
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    bridge: BridgeStore,
    coordinator: ArtworkCoordinator,
    stateStore: StateStore,
    appearancePrefs: AppearancePrefs,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val toast = rememberToastHostState()
    val visibility = rememberBottomBarVisibility()
    val liquid = rememberGlassLiquidState()
    val frosted = appearancePrefs.frostedBar && isRealTimeBlurAvailable()

    fun refresh() { revision++ }

    // Watchdog: when enabled, verify referenced artwork files exist each time the app opens.
    LaunchedEffect(Unit) {
        if (stateStore.autoRestoreWatchdog) {
            withContext(Dispatchers.IO) { runCatching { coordinator.selfHeal() } }
        }
    }

    ApkUiKitTheme(appearance = appearance) {
        Box(
            Modifier
                .fillMaxSize()
                .liquefiableBackdrop(if (frosted) liquid else null),
        ) {
            PageColumn(Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> StatusScreen(bridge, coordinator, stateStore, revision, ::refresh, toast, onOpenHookSettings = { tab = 3 })
                    1 -> CardsScreen(bridge, coordinator, revision, ::refresh, toast)
                    2 -> TimelineScreen(stateStore, revision)
                    3 -> SettingsScreen(
                        bridge, coordinator, stateStore, appearancePrefs, revision,
                        onOpenAppearance = { showAppearance = true }, toast, ::refresh,
                    )
                }
            }

            AnimatedVisibility(
                visible = visibility.visible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(240)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            ) {
                Box(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
                    FloatingCapsuleBar(
                        items = listOf(
                            FloatingNavItem(android.R.drawable.ic_dialog_info, "状态"),
                            FloatingNavItem(android.R.drawable.ic_menu_view, "卡片"),
                            FloatingNavItem(android.R.drawable.ic_menu_today, "时间线"),
                            FloatingNavItem(android.R.drawable.ic_menu_manage, "设置"),
                        ),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        frosted = frosted,
                        liquidState = if (frosted) liquid else null,
                    )
                }
            }

            ToastHost(state = toast, modifier = Modifier.align(Alignment.BottomCenter), bottomPadding = 108.dp)
        }
        if (showAppearance) {
            AppearanceScreen(
                appearance = appearance,
                onAppearanceChange = onAppearanceChange,
                appearancePrefs = appearancePrefs,
                onDismiss = { showAppearance = false },
            )
        }
    }
}
