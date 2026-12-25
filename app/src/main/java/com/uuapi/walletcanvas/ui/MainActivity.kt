package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.FloatingCapsuleBar
import com.uuapi.apkuikit.FloatingNavItem
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHost
import com.uuapi.apkuikit.isRealTimeBlurAvailable
import com.uuapi.apkuikit.liquefiableBackdrop
import com.uuapi.apkuikit.rememberBottomBarVisibility
import com.uuapi.apkuikit.rememberGlassLiquidState
import com.uuapi.apkuikit.rememberToastHostState
import com.uuapi.apkuikit.theme.ApkUiKitTheme
import com.uuapi.apkuikit.theme.AppearanceSettings
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ACTION_TOGGLE_PRIVACY = "com.uuapi.walletcanvas.ACTION_TOGGLE_PRIVACY"
private const val ACTION_OPEN_CARDS = "com.uuapi.walletcanvas.ACTION_OPEN_CARDS"
private const val ACTION_OPEN_HOOK = "com.uuapi.walletcanvas.ACTION_OPEN_HOOK"
private const val KEY_UNLOCKED = "unlocked"

private data class StartAction(
    val tab: Int = 0,
    val openHook: Boolean = false,
    val togglePrivacy: Boolean = false,
    val recipeJson: String? = null,
)

private fun parseStart(intent: Intent?): StartAction {
    if (intent == null) return StartAction()
    return when (intent.action) {
        ACTION_TOGGLE_PRIVACY -> StartAction(togglePrivacy = true)
        ACTION_OPEN_CARDS -> StartAction(tab = 1)
        ACTION_OPEN_HOOK -> StartAction(tab = 3, openHook = true)
        Intent.ACTION_VIEW -> {
            val data = intent.data
            if (data != null && data.scheme == "walletcanvas" && data.host == "recipe") {
                StartAction(tab = 1, recipeJson = data.getQueryParameter("data"))
            } else {
                StartAction()
            }
        }
        else -> StartAction()
    }
}

class MainActivity : ComponentActivity() {
    private var unlocked = false

    private val lockLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            unlocked = true
            startApp()
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the unlock across configuration changes and shortcut-triggered recreate(), so the
        // device credential is not requested again right after the user has verified it.
        unlocked = savedInstanceState?.getBoolean(KEY_UNLOCKED) ?: false
        val stateStore = StateStore(this)
        applySecureFlag(stateStore)
        if (stateStore.appLockEnabled && !unlocked && launchDeviceCredential()) return
        startApp()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_UNLOCKED, unlocked)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val stateStore = StateStore(this)
        if (stateStore.appLockEnabled && !unlocked) {
            if (!launchDeviceCredential()) finish()
            return
        }
        val start = parseStart(intent)
        if (start.togglePrivacy) {
            // Toggling from a shortcut must not recreate the activity (that would toggle twice).
            togglePrivacy(
                ArtworkCoordinator(BridgeStore(BridgeStore.RootFs()), stateStore),
                BridgeStore(BridgeStore.RootFs()),
            )
            return
        }
        recreate()
    }

    private fun applySecureFlag(stateStore: StateStore) {
        if (stateStore.secureScreen) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun launchDeviceCredential(): Boolean {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return false
        val intent = keyguard.createConfirmDeviceCredentialIntent("WalletCanvas 已锁定", "验证设备凭证以打开") ?: return false
        lockLauncher.launch(intent)
        return true
    }

    private fun startApp() {
        val stateStore = StateStore(this)
        val prefs = AppearancePrefs(this)
        val bridge = BridgeStore(BridgeStore.RootFs())
        val coordinator = ArtworkCoordinator(bridge, stateStore)
        val start = parseStart(intent)
        if (start.togglePrivacy) togglePrivacy(coordinator, bridge)
        setContent {
            // AppearanceSettings is persisted in AppearancePrefs; it is not Bundle-saveable.
            var appearance by remember { mutableStateOf(prefs.load()) }
            WalletCanvasRoot(
                appearance = appearance,
                onAppearanceChange = {
                    appearance = it
                    prefs.save(it)
                },
                bridge = bridge,
                coordinator = coordinator,
                stateStore = stateStore,
                appearancePrefs = prefs,
                initialTab = start.tab,
                openHookInitially = start.openHook,
                recipeJson = start.recipeJson,
            )
        }
    }

    private fun togglePrivacy(coordinator: ArtworkCoordinator, bridge: BridgeStore) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val next = if (bridge.readConfig().globalMode == "privacy") "normal" else "privacy"
                    coordinator.setGlobalMode(next)
                }.getOrNull()
            }
            Toast.makeText(this@MainActivity, result?.message ?: "操作失败", Toast.LENGTH_SHORT).show()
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
    initialTab: Int,
    openHookInitially: Boolean,
    recipeJson: String?,
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(!stateStore.onboardingDone) }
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

    // Deep link: walletcanvas://recipe?data=<json> imports the recipe as a saved design.
    LaunchedEffect(recipeJson) {
        val raw = recipeJson ?: return@LaunchedEffect
        val parsed = parseRecipe(raw)
        if (parsed == null) {
            toast.error("配方链接无效")
            return@LaunchedEffect
        }
        val now = System.currentTimeMillis()
        val saved = withContext(Dispatchers.IO) {
            runCatching { coordinator.saveDesign(parsed.copy(id = "imported_$now", updatedAt = now)) }.getOrNull()
        }
        if (saved?.ok == true) {
            toast.success("已导入配方，可在卡片页选择")
            tab = 1
        } else {
            toast.error(saved?.message ?: "导入配方失败")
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
                    1 -> CardsScreen(bridge, coordinator, stateStore, revision, ::refresh, toast)
                    2 -> TimelineScreen(stateStore, revision)
                    3 -> SettingsScreen(
                        bridge, coordinator, stateStore, appearancePrefs, revision,
                        onOpenAppearance = { showAppearance = true }, toast, ::refresh,
                        showHookEditorInitially = openHookInitially,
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
                            FloatingNavItem(R.drawable.ic_wc_info, "状态"),
                            FloatingNavItem(R.drawable.ic_wc_cards, "卡片"),
                            FloatingNavItem(R.drawable.ic_wc_time, "时间线"),
                            FloatingNavItem(R.drawable.ic_wc_tune, "设置"),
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
        if (showGuide) {
            StyleBottomSheet(
                title = "欢迎使用 WalletCanvas",
                onDismissRequest = {
                    stateStore.onboardingDone = true
                    showGuide = false
                },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    ApkUiKitText("三步完成第一张卡面替换：", role = ApkUiTextRole.ActionLabel)
                    Spacer(Modifier.height(8.dp))
                    ApkUiKitText("1. 在 LSPosed 中启用模块，作用域勾选 Google Wallet，并重启 Wallet。", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(6.dp))
                    ApkUiKitText("2. 进入「状态 → 配置 Hook 位点」，填写当前 Wallet 版本的卡面 URL 入口；或在「设置 → Hook 位点」开启自动探测图片加载入口（实验）。", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(6.dp))
                    ApkUiKitText("3. 打开一次 Google Wallet 浏览卡片，回到「卡片」页选择设计套用。", role = ApkUiTextRole.Note)
                    Spacer(Modifier.height(14.dp))
                    StyleButton(
                        text = "开始使用",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            stateStore.onboardingDone = true
                            showGuide = false
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
