package com.uuapi.walletcanvas.core.state

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.uuapi.walletcanvas.core.model.TimelineEvent
import com.uuapi.walletcanvas.core.model.TimelineKind
import org.json.JSONArray
import org.json.JSONObject

/** Local app preferences and timeline; the shared card/design state lives in BridgeConfig. */
class StateStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("walletcanvas_state", Context.MODE_PRIVATE)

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

    /** When enabled, each successful apply / import writes a config snapshot under Downloads. */
    var autoBackupEnabled: Boolean
        get() = prefs.getBoolean("auto_backup", true)
        set(value) = prefs.edit().putBoolean("auto_backup", value).apply()

    /**
     * Writes a config snapshot to Downloads/WalletCanvas/backups via MediaStore (no permission
     * needed on API 29+) and keeps only the newest [keep] files.
     */
    fun writeBackup(json: String): Boolean = runCatching {
        val resolver = appContext.contentResolver
        val name = "walletcanvas-backup-${System.currentTimeMillis()}.json"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/WalletCanvas/backups")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        pruneBackups(resolver)
        true
    }.getOrDefault(false)

    private fun pruneBackups(resolver: android.content.ContentResolver) {
        runCatching {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("%WalletCanvas/backups%", "walletcanvas-backup-%")
            val ids = mutableListOf<Long>()
            resolver.query(collection, projection, selection, args, "${MediaStore.Downloads.DATE_ADDED} DESC").use { cursor ->
                if (cursor != null) {
                    while (cursor.moveToNext()) ids += cursor.getLong(0)
                }
            }
            ids.drop(BACKUP_KEEP).forEach { id ->
                runCatching { resolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null) }
            }
        }
    }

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

    private companion object {
        const val BACKUP_KEEP = 10
    }
}
