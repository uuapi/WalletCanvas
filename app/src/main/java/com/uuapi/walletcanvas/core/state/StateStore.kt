package com.uuapi.walletcanvas.core.state

import android.content.Context
import com.uuapi.walletcanvas.core.model.TimelineEvent
import com.uuapi.walletcanvas.core.model.TimelineKind
import org.json.JSONArray
import org.json.JSONObject

/** Local app preferences and timeline; the shared card/design state lives in BridgeConfig. */
class StateStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("walletcanvas_state", Context.MODE_PRIVATE)

    var privacyMode: Boolean
        get() = prefs.getBoolean("privacy_mode", false)
        set(value) = prefs.edit().putBoolean("privacy_mode", value).apply()

    var autoSkinNewCards: Boolean
        get() = prefs.getBoolean("auto_skin_new", false)
        set(value) = prefs.edit().putBoolean("auto_skin_new", value).apply()

    var autoRestoreWatchdog: Boolean
        get() = prefs.getBoolean("watchdog", false)
        set(value) = prefs.edit().putBoolean("watchdog", value).apply()

    /** Wallet versionName that last produced an active hook; used to warn after Wallet updates. */
    var activeWalletVersion: String?
        get() = prefs.getString("active_wallet_version", null)
        set(value) = prefs.edit().putString("active_wallet_version", value).apply()

    fun addEvent(kind: TimelineKind, title: String, detail: String = "") {
        val list = events().toMutableList()
        list.add(0, TimelineEvent(kind = kind, title = title, detail = detail))
        prefs.edit().putString("timeline", JSONArray().apply {
            list.take(200).forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id); put("kind", e.kind.name)
                    put("title", e.title); put("detail", e.detail)
                })
            }
        }.toString()).apply()
    }

    fun events(): List<TimelineEvent> {
        val raw = prefs.getString("timeline", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                TimelineEvent(
                    id = o.optLong("id"),
                    kind = runCatching { TimelineKind.valueOf(o.optString("kind")) }.getOrDefault(TimelineKind.STATUS),
                    title = o.optString("title"),
                    detail = o.optString("detail"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearTimeline() = prefs.edit().remove("timeline").apply()
}
