package com.uuapi.walletcanvas.core.state

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.core.net.toUri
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
        set(value) = prefs.edit { putBoolean("privacy_mode", value) }

    var autoSkinNewCards: Boolean
        get() = prefs.getBoolean("auto_skin_new", false)
        set(value) = prefs.edit { putBoolean("auto_skin_new", value) }

    var autoRestoreWatchdog: Boolean
        get() = prefs.getBoolean("watchdog", false)
        set(value) = prefs.edit { putBoolean("watchdog", value) }

    /** Wallet versionName that last produced an active hook; used to warn after Wallet updates. */
    var activeWalletVersion: String?
        get() = prefs.getString("active_wallet_version", null)
        set(value) = prefs.edit { putString("active_wallet_version", value) }

    /** When enabled, successful config changes (apply, restore, rollback, rules, import) write a snapshot under Downloads. */
    var autoBackupEnabled: Boolean
        get() = prefs.getBoolean("auto_backup", true)
        set(value) = prefs.edit { putBoolean("auto_backup", value) }

    /** Requires device credential (PIN / pattern / biometric) before showing the app. */
    var appLockEnabled: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) = prefs.edit { putBoolean("app_lock", value) }

    /** Sets FLAG_SECURE so screenshots and recents thumbnails are blocked. */
    var secureScreen: Boolean
        get() = prefs.getBoolean("secure_screen", false)
        set(value) = prefs.edit { putBoolean("secure_screen", value) }

    /** Whether the first-run guide has been dismissed. */
    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit { putBoolean("onboarding_done", value) }

    /** Template ids the user starred in the design editor. */
    var favoriteTemplates: Set<String>
        get() = prefs.getStringSet("fav_templates", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit { putStringSet("fav_templates", value) }

    /** Most recently used template ids, newest first (max 6). */
    var recentTemplates: List<String>
        get() = prefs.getString("recent_templates", "").orEmpty().split(',').filter { it.isNotBlank() }
        set(value) = prefs.edit { putString("recent_templates", value.take(6).joinToString(",")) }

    fun markTemplateUsed(id: String) {
        recentTemplates = listOf(id) + recentTemplates.filter { it != id }
    }

    fun toggleFavoriteTemplate(id: String): Set<String> {
        val current = favoriteTemplates
        val next = if (id in current) current - id else current + id
        favoriteTemplates = next
        return next
    }

    /** Appends a (resolve, hit) sample for the status page sparkline; identical tails are skipped. */
    fun addHitSample(resolve: Int, hit: Int) {
        val samples = hitSamples().toMutableList()
        val last = samples.lastOrNull()
        if (last != null && last.resolve == resolve && last.hit == hit) return
        samples += HitSample(System.currentTimeMillis(), resolve, hit)
        prefs.edit {
            putString(
                "hit_samples",
                samples.takeLast(HIT_SAMPLE_KEEP).joinToString(";") { "${it.ts},${it.resolve},${it.hit}" },
            )
        }
    }

    fun hitSamples(): List<HitSample> {
        val raw = prefs.getString("hit_samples", "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(';').mapNotNull { part ->
            val fields = part.split(',')
            if (fields.size != 3) return@mapNotNull null
            val ts = fields[0].toLongOrNull() ?: return@mapNotNull null
            val resolve = fields[1].toIntOrNull() ?: return@mapNotNull null
            val hit = fields[2].toIntOrNull() ?: return@mapNotNull null
            HitSample(ts, resolve, hit)
        }
    }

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
        val stream = resolver.openOutputStream(uri)
        if (stream == null) {
            // A half-created MediaStore row would show up as an empty backup in Downloads.
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
        val written = runCatching {
            stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        }.isSuccess
        if (!written) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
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

    /**
     * Automatic backups under Downloads/WalletCanvas/backups visible to this app, newest first.
     * An unreadable provider yields an empty list; the sheet shows its own empty state.
     */
    fun listBackups(): List<BackupEntry> = runCatching {
        val resolver = appContext.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.DATE_ADDED,
            MediaStore.Downloads.SIZE,
        )
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%WalletCanvas/backups%", "walletcanvas-backup-%")
        val rows = mutableListOf<BackupEntry>()
        resolver.query(collection, projection, selection, args, "${MediaStore.Downloads.DATE_ADDED} DESC").use { cursor ->
            if (cursor != null) {
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val timestamp = backupTimestamp(name) ?: (cursor.getLong(dateCol) * 1000L)
                    rows += BackupEntry(
                        uri = ContentUris.withAppendedId(collection, cursor.getLong(idCol)).toString(),
                        name = name,
                        timestamp = timestamp,
                        sizeBytes = cursor.getLong(sizeCol),
                    )
                }
            }
        }
        rows.sortedByDescending { it.timestamp }
    }.getOrDefault(emptyList())

    /** Reads a backup returned by [listBackups]; null when it disappeared or cannot be read. */
    fun readBackup(entry: BackupEntry): String? = runCatching {
        appContext.contentResolver.openInputStream(entry.uri.toUri())?.bufferedReader()?.use { it.readText() }
    }.getOrNull()

    fun addEvent(kind: TimelineKind, title: String, detail: String = "") {
        val list = events().toMutableList()
        list.add(0, TimelineEvent(kind = kind, title = title, detail = detail))
        prefs.edit {
            putString("timeline", JSONArray().apply {
                list.take(200).forEach { e ->
                    put(JSONObject().apply {
                        put("id", e.id); put("kind", e.kind.name)
                        put("title", e.title); put("detail", e.detail)
                    })
                }
            }.toString())
        }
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

    fun clearTimeline() = prefs.edit { remove("timeline") }

    private companion object {
        const val BACKUP_KEEP = 10
        const val HIT_SAMPLE_KEEP = 30
    }
}

/** One resolve/hit counter snapshot for the status page trend chart. */
data class HitSample(val ts: Long, val resolve: Int, val hit: Int)
