package com.uuapi.walletcanvas.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.state.ArtworkCoordinator
import com.uuapi.walletcanvas.core.state.BridgeStore
import com.uuapi.walletcanvas.core.state.StateStore

/**
 * Home-screen widget: shows the hook state and toggles privacy card mode with one tap.
 * Root reads / writes run on a background thread (goAsync), RemoteViews are updated after.
 */
class StatusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val bridge = BridgeStore(BridgeStore.RootFs())
                val snapshot = bridge.readUiSnapshot(includeSeen = false)
                val config = snapshot.config
                val status = snapshot.status
                val privacy = config.globalMode == "privacy"
                // Never present a failed read as "still waiting for Wallet" or "privacy off".
                val text = when {
                    !snapshot.configHealthy && !snapshot.statusHealthy -> "读取配置与状态失败"
                    !snapshot.configHealthy -> "读取卡面配置失败"
                    !snapshot.statusHealthy -> "读取模块状态失败"
                    else -> buildString {
                        append(
                            when (status.state) {
                                "active" ->
                                    if (status.replaceSites > 0) "卡面替换生效中"
                                    else "正在准备卡面入口"
                                "observing" -> "等待打开 Google Wallet"
                                "unconfigured" -> "打开 Google Wallet 后自动适配"
                                "loading" -> "正在准备卡面入口"
                                "failed" -> "卡面入口适配失败"
                                else -> "等待打开 Google Wallet"
                            },
                        )
                        if (privacy) append(" · 隐私素卡已开启")
                    }
                }
                appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id, text) }
            } finally {
                pending.finish()
            }
        }.start()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TOGGLE_PRIVACY) return
        val pending = goAsync()
        Thread {
            try {
                val bridge = BridgeStore(BridgeStore.RootFs())
                val coordinator = ArtworkCoordinator(bridge, StateStore(context))
                // Unreadable config: skip the tap instead of guessing the current mode.
                val mode = bridge.readConfigOrNull()
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, StatusWidgetProvider::class.java))
                if (mode == null) {
                    ids.forEach { id -> updateWidget(context, manager, id, "读取卡面配置失败") }
                } else {
                    val next = if (mode.globalMode == "privacy") "normal" else "privacy"
                    val result = coordinator.setGlobalMode(next)
                    val text = when {
                        !result.ok -> "切换失败，请检查 root 权限"
                        next == "privacy" -> "隐私素卡已开启"
                        else -> "隐私素卡已关闭"
                    }
                    ids.forEach { id -> updateWidget(context, manager, id, text) }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int, text: String) {
        val views = RemoteViews(context.packageName, R.layout.widget_status)
        views.setTextViewText(R.id.widget_status, text)
        val toggleIntent = Intent(context, StatusWidgetProvider::class.java).setAction(ACTION_TOGGLE_PRIVACY)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getBroadcast(context, 0, toggleIntent, flags)
        views.setOnClickPendingIntent(R.id.widget_toggle, pending)
        manager.updateAppWidget(widgetId, views)
    }

    companion object {
        const val ACTION_TOGGLE_PRIVACY = "com.uuapi.walletcanvas.widget.TOGGLE_PRIVACY"
    }
}
