package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.R

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.FloatingCapsuleBar
import com.uuapi.apkuikit.FloatingNavItem
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.ToastHost
import com.uuapi.apkuikit.isRealTimeBlurAvailable
import com.uuapi.apkuikit.liquefiableBackdrop
import com.uuapi.apkuikit.motionDuration
import com.uuapi.apkuikit.motionEnabled
import com.uuapi.apkuikit.rememberBottomBarVisibility
import com.uuapi.apkuikit.rememberGlassLiquidState
import com.uuapi.apkuikit.rememberToastHostState
import com.uuapi.apkuikit.theme.ApkUiKitTheme
import com.uuapi.apkuikit.theme.AppearanceSettings
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ACTION_TOGGLE_PRIVACY = "com.uuapi.walletcanvas.ACTION_TOGGLE_PRIVACY"
private const val ACTION_OPEN_CARDS = "com.uuapi.walletcanvas.ACTION_OPEN_CARDS"
private const val KEY_UNLOCKED = "unlocked"

private data class StartAction(
    val tab: Int = 0,
    val togglePrivacy: Boolean = false,
    val recipeJson: String? = null,
)

private fun parseStart(intent: Intent?): StartAction {
    if (intent == null) return StartAction()
    return when (intent.action) {
        ACTION_TOGGLE_PRIVACY -> StartAction(togglePrivacy = true)
        ACTION_OPEN_CARDS -> StartAction(tab = 1)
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
        if (stateStore.appLockEnabled && !unlocked) {
            if (launchDeviceCredential()) return
            // No secure lock screen (PIN / pattern / password / biometrics) is enrolled, so the
            // device credential cannot be shown. Never fall through unlocked: close the app and
            // say why instead of silently bypassing the lock.
            Toast.makeText(this, "应用锁需要先设置锁屏密码或生物识别，当前无法验证，已退出", Toast.LENGTH_LONG).show()
            finish()
            return
        }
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
                recipeJson = start.recipeJson,
            )
        }
    }

    private fun togglePrivacy(coordinator: ArtworkCoordinator, bridge: BridgeStore) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Unreadable config: do not guess the current mode, or the toggle could pick
                    // the wrong direction.
                    val mode = bridge.readConfigOrNull() ?: return@runCatching null
                    val next = if (mode.globalMode == "privacy") "normal" else "privacy"
                    coordinator.setGlobalMode(next)
                }.getOrNull()
            }
            Toast.makeText(this@MainActivity, result?.message ?: "读取配置失败，操作未执行", Toast.LENGTH_SHORT).show()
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
    recipeJson: String?,
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(!stateStore.onboardingDone) }
    var revision by remember { mutableIntStateOf(0) }
    val toast = rememberToastHostState()
    val visibility = rememberBottomBarVisibility()
    val liquid = rememberGlassLiquidState()
    // frostedBar lives in SharedPreferences (plain getter, not Compose state): mirror it locally
    // so the switch and the glass bottom bar react on the very next frame.
    var frostedBar by remember { mutableStateOf(appearancePrefs.frostedBar) }
    val frosted = frostedBar && isRealTimeBlurAvailable()
    val scope = rememberCoroutineScope()

    fun refresh() { revision++ }

    // Watchdog: when enabled, verify referenced artwork files exist each time the app opens.
    LaunchedEffect(Unit) {
        if (stateStore.autoRestoreWatchdog) {
            withContext(Dispatchers.IO) { runCatching { coordinator.selfHeal() } }
        }
    }

    // Deep link: walletcanvas://recipe?data=<json> is untrusted input from another app. Parse it
    // and ask for confirmation first; the recipe is only saved after the user agrees.
    var pendingRecipe by remember { mutableStateOf<DesignSpec?>(null) }
    LaunchedEffect(recipeJson) {
        val raw = recipeJson ?: return@LaunchedEffect
        val parsed = parseRecipe(raw)
        if (parsed == null) {
            toast.error("配方链接无效")
            return@LaunchedEffect
        }
        pendingRecipe = parsed
    }

    val cardsUi = rememberCardsUi(
        bridge = bridge,
        coordinator = coordinator,
        stateStore = stateStore,
        revision = revision,
        active = tab == 1,
        toast = toast,
        onRefresh = ::refresh,
    )

    ApkUiKitTheme(appearance = appearance) {
        WcSystemBars()
        Box(
            Modifier
                .fillMaxSize()
                .liquefiableBackdrop(if (frosted) liquid else null),
        ) {
            // Each tab owns a separate page column whose saveable state (including the LazyColumn
            // scroll position) is kept per tab, so switching tabs no longer resets where you were.
            val pageStates = rememberSaveableStateHolder()
            val motion = motionEnabled()
            val enterMillis = motionDuration(260)
            val exitMillis = motionDuration(150)
            // Android 15+ enforces edge-to-edge, so the page title would otherwise sit under the
            // status bar clock. Older versions already inset the content and report zero insets.
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    if (!motion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        // Incoming page rises a little and fades in over the outgoing one, which
                        // fades out faster so the two never look muddy.
                        (fadeIn(tween(enterMillis, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(enterMillis, easing = FastOutSlowInEasing)) { it / 18 }) togetherWith
                            fadeOut(tween(exitMillis))
                    }.using(SizeTransform(clip = false))
                },
                label = "tabPage",
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
            ) { page ->
                pageStates.SaveableStateProvider(page) {
                    PageColumn(Modifier.fillMaxSize()) {
                        when (page) {
                            0 -> StatusScreen(bridge, coordinator, stateStore, revision, ::refresh, toast)
                            1 -> CardsScreen(cardsUi)
                            2 -> TimelineScreen(stateStore, revision, ::refresh)
                            3 -> SettingsScreen(
                                bridge, coordinator, stateStore, appearancePrefs, revision,
                                onOpenAppearance = { showAppearance = true }, toast, ::refresh,
                            )
                        }
                    }
                }
            }

            // Sheets/editors live outside the lazy list so scrolling or recycling rows cannot
            // dismiss them.
            if (tab == 1) CardsOverlays(cardsUi)

            AnimatedVisibility(
                visible = visibility.visible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(motionDuration(240))) { it } + fadeIn(tween(motionDuration(200))),
                exit = slideOutVertically(tween(motionDuration(200))) { it } + fadeOut(tween(motionDuration(160))),
            ) {
                Box(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
                    FloatingCapsuleBar(
                        items = listOf(
                            FloatingNavItem(R.drawable.ic_ui_nav_status, "状态"),
                            FloatingNavItem(R.drawable.ic_ui_card, "卡片"),
                            FloatingNavItem(R.drawable.ic_ui_nav_timeline, "时间线"),
                            FloatingNavItem(R.drawable.ic_ui_settings, "设置"),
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
                frostedBar = frostedBar,
                onFrostedChange = {
                    frostedBar = it
                    appearancePrefs.frostedBar = it
                },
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
                    WcHero(
                        eyebrow = "三步上手",
                        headline = "三步完成第一张卡面替换",
                        message = "识别到卡片后，就能在「卡片」页套用内置模板或自定义设计。",
                    )
                    Spacer(Modifier.height(14.dp))
                    WcGuideStep(
                        index = 1,
                        title = "启用模块并重启 Wallet",
                        body = "在 LSPosed 中启用模块，作用域勾选 Google Wallet，并重启 Wallet。",
                    )
                    WcGuideStep(
                        index = 2,
                        title = "自动适配卡面入口",
                        body = "打开一次 Google Wallet，模块会自动适配当前版本的卡面入口，无需手动设置。",
                    )
                    WcGuideStep(
                        index = 3,
                        title = "打开 Wallet 后套用设计",
                        body = "打开一次 Google Wallet 浏览卡片，回到「卡片」页选择设计套用。",
                    )
                    Spacer(Modifier.height(16.dp))
                    StyleButton(
                        text = "开始使用",
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            stateStore.onboardingDone = true
                            showGuide = false
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        pendingRecipe?.let { recipe ->
            ConfirmDialog(
                visible = true,
                title = "导入分享的配方？",
                message = "来自外部链接的「${recipe.name}」将作为新设计保存到设计库，不会自动套用到任何卡片。请仅在确认来源可信时导入。",
                confirmLabel = "导入",
                dismissLabel = "取消",
                onConfirm = {
                    pendingRecipe = null
                    val now = System.currentTimeMillis()
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching { coordinator.saveDesign(recipe.copy(id = "imported_$now", updatedAt = now)) }.getOrNull()
                        }
                        if (saved?.ok == true) {
                            toast.success("已导入配方，可在「卡片」页套用")
                            tab = 1
                        } else {
                            toast.error(saved?.message ?: "导入配方失败")
                        }
                    }
                },
                onDismiss = { pendingRecipe = null },
            )
        }
    }
}


private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Keeps the status-bar and navigation-bar icons legible: dark icons on light themes, light icons
 * on dark themes. Re-evaluated whenever the active ApkUiKit skin / colour mode changes.
 */
@Composable
private fun WcSystemBars() {
    val view = LocalView.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
}
