package com.uuapi.walletcanvas.hook

import android.content.res.Configuration
import android.content.res.Resources
import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.model.SkinRule
import com.uuapi.walletcanvas.core.state.BridgeStore
import java.io.File
import java.time.LocalDate
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * The single decision point shared by all hook sites. Returns a file:// URI or null to pass through.
 *
 * Runs on Wallet's image-loading path, so it keeps a cached config snapshot (invalidated by the
 * file stamp), coalesces repeated observations of the same URL, and never compacts seen.json on
 * every call. Hit counters are flushed to status.json at a throttled interval.
 */
class ArtworkResponder(private val bridge: BridgeStore) {
    @Volatile private var cachedConfig: BridgeConfig? = null
    @Volatile private var cachedStamp: String? = null
    private val recentSeen = LinkedHashMap<String, Long>(128, 0.75f, true)

    /** URL -> (canonical key, raw key). One card load can pass through several hooked setters. */
    private val keyCache = object : LinkedHashMap<String, Pair<String, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String>>?): Boolean =
            size > KEY_CACHE_SIZE
    }
    private val counterLock = Any()
    private var resolveCount = 0
    private var hitCount = 0
    private var lastResolve = ""
    private var lastFlushAt = 0L
    /** Portion of the local counters already added to status.json; only advanced after a successful write. */
    private var flushedResolve = 0
    private var flushedHit = 0
    private var batteryWarnedAt = 0L

    /**
     * Single background writer for seen.json. Appends happen on Wallet's Uri.parse / image-loading
     * threads, so the file I/O is queued here: it never blocks the caller and the single thread
     * keeps appended JSON lines from interleaving. State is only touched by this thread.
     */
    private val seenWriter = Executors.newSingleThreadExecutor { r ->
        Thread(r, "walletcanvas-seen").apply { isDaemon = true }
    }
    private var seenWrites = 0

    /**
     * Passive observation for diagnostic hook sites (e.g. Uri.parse): records the URL in seen.json
     * without deciding on or returning any replacement. Only plausible artwork URLs are recorded;
     * Uri.parse sees every http URL in Wallet, and recording all of them would push real cards out
     * of the bounded seen list.
     */
    fun observe(artUrl: String, context: String = "observe") {
        if (artUrl.isBlank() || !artUrl.startsWith("http")) return
        // Cheap shape check first: Uri.parse sees every URL Wallet builds, and most are not
        // remote images, so those skip the config read unless they are an already-mapped card.
        val likely = ArtworkKeys.isLikelyArtworkUrl(artUrl)
        val (key, rawKey) = keysFor(artUrl)
        val config = if (likely) null else currentConfig()
        if (config != null && !isMapped(config, key, rawKey)) return
        recordSeen(artUrl, key, context)
    }

    fun resolve(artUrl: String, context: String = "unknown"): String? {
        if (artUrl.isBlank() || !artUrl.startsWith("http")) return null

        // Card identity is based on the canonical URL so rotated signed tokens keep mapping to
        // the same card; raw-key lookups stay supported for mappings written by older builds.
        val (key, rawKey) = keysFor(artUrl)
        val config = currentConfig()
        // Manually configured sites only ever see card-art URLs. The experimental image-loader
        // auto hook sees every image in Wallet, so at auto/observe sites only already-mapped URLs
        // or ones on the image CDN that hosts card art count as tracked: the same gate guards the
        // seen record, the global modes and the scenario rules, so icons and illustrations loaded
        // from other hosts are never replaced.
        val trustedSite = context != "auto" && context != "observe"
        val tracked = trustedSite || isMapped(config, key, rawKey) || ArtworkKeys.isCardArtCdn(artUrl)
        if (tracked) recordSeen(artUrl, key, context)

        // F2: global privacy / demo override beats every per-card mapping.
        if (tracked && (config.globalMode == "privacy" || config.globalMode == "demo")) {
            return counted(bridge.artworkUri("__${config.globalMode}.png"), artUrl)
        }

        // Per-card switches beat scenario rules: a card the user disabled or hid must not be
        // taken over by dark-mode / schedule / rotation rules.
        val matched = config.cards[key]?.let { key to it } ?: config.cards[rawKey]?.let { rawKey to it }
        if (matched != null) {
            val (_, card) = matched
            if (!card.enabled) return counted(null, artUrl)
            // Per-card privacy: only this card is served the privacy artwork.
            if (card.hidden) {
                return counted(bridge.artworkUri("__privacy.png"), artUrl)
            }
        }

        // F3: scenario rules — dark mode, scheduled window, daily rotation (tracked URLs only,
        // otherwise the auto hook would reskin every illustration while a rule is active).
        if (tracked) resolveRuleTheme(config)?.let { return counted(it, artUrl) }

        if (matched != null) {
            // Hash with the key the mapping is stored under: mappings created by older builds used
            // the raw URL hash, newer ones the canonical hash.
            val (cardLookupKey, card) = matched
            val designId = rotateDesign(card, config) ?: slotDesign(card, context) ?: return counted(null, artUrl)
            val spec = config.designs[designId] ?: return counted(null, artUrl)
            val hash = ArtworkKeys.artworkHash(designId, spec.updatedAt, cardLookupKey, spec.accentFromCard)
            return counted(bridge.artworkFileUri(hash), artUrl)
        }

        // Auto-skin fallback applies only to user-configured hook sites: the experimental
        // Glide/Coil auto hook sees every image in Wallet, not just card art.
        val designId = if (config.autoSkinNewCards && trustedSite) {
            config.designs[FALLBACK_DESIGN_ID]?.id
        } else {
            null
        }
        if (designId == null) return counted(null, artUrl)
        val spec = config.designs[designId] ?: return counted(null, artUrl)
        val hash = ArtworkKeys.artworkHash(designId, spec.updatedAt, key, spec.accentFromCard)
        return counted(bridge.artworkFileUri(hash), artUrl)
    }

    private fun isMapped(config: BridgeConfig, key: String, rawKey: String): Boolean =
        config.cards.containsKey(key) || config.cards.containsKey(rawKey)

    /** SHA-256 of the canonical and the raw URL, cached per URL. */
    private fun keysFor(url: String): Pair<String, String> {
        synchronized(keyCache) { keyCache[url]?.let { return it } }
        val pair = ArtworkKeys.sha256(ArtworkKeys.canonicalize(url)) to ArtworkKeys.sha256(url)
        synchronized(keyCache) { keyCache[url] = pair }
        return pair
    }

    private fun slotDesign(card: CardDesign, context: String): String? = when (context) {
        "tap", "quickdraw" -> card.tapDesignId ?: card.listDesignId
        else -> card.listDesignId
    }

    /** Per-card rotation: picks one of the card's rotateDesignIds by epoch day. */
    private fun rotateDesign(card: CardDesign, config: BridgeConfig): String? {
        if (card.rotateDesignIds.isEmpty()) return null
        val index = (LocalDate.now().toEpochDay() % card.rotateDesignIds.size).toInt()
        val picked = card.rotateDesignIds[index]
        return picked.takeIf { config.designs.containsKey(it) }
    }

    /**
     * Battery directories under sysfs: every power_supply entry whose type is Battery, followed by
     * the common names as a fallback for devices that do not expose a readable type file.
     */
    private val batteryDirs: List<File> by lazy {
        val root = File("/sys/class/power_supply")
        val typed = runCatching {
            root.listFiles().orEmpty().filter { dir ->
                dir.isDirectory && runCatching {
                    File(dir, "type").readText().trim().equals("Battery", ignoreCase = true)
                }.getOrDefault(false)
            }
        }.getOrDefault(emptyList())
        val common = listOf("battery", "Battery", "BAT0", "BAT1", "bms").map { File(root, it) }.filter { it.isDirectory }
        (typed + common).distinctBy { it.absolutePath }
    }

    /** Reads a battery attribute from the first directory that has a non-empty value. */
    private fun readBattery(name: String): String? {
        for (dir in batteryDirs) {
            val text = runCatching { File(dir, name).readText().trim() }.getOrNull()
            if (!text.isNullOrEmpty()) return text
        }
        return null
    }

    private fun warnBatteryUnavailable(what: String) {
        val now = System.currentTimeMillis()
        if (now - batteryWarnedAt < BATTERY_WARN_INTERVAL_MS) return
        batteryWarnedAt = now
        android.util.Log.w("WalletCanvas", "battery $what unreadable under /sys/class/power_supply; rule treated as not matching")
    }

    /** Reads sysfs battery status (world-readable, no permission needed inside Wallet process). */
    private fun isCharging(): Boolean {
        val status = readBattery("status")
        if (status == null) {
            warnBatteryUnavailable("status")
            return false
        }
        return status.equals("Charging", ignoreCase = true) || status.equals("Full", ignoreCase = true)
    }

    /** Battery percentage 0..100, or -1 when unreadable. */
    private fun batteryLevel(): Int {
        val raw = readBattery("capacity")
        val level = raw?.toIntOrNull()?.takeIf { it in 0..100 }
        if (level == null) {
            warnBatteryUnavailable("capacity")
            return -1
        }
        return level
    }

    private fun isNightMode(): Boolean {
        val mode = runCatching {
            Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        }.getOrDefault(Configuration.UI_MODE_NIGHT_NO)
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    /** First enabled rule whose condition holds and whose artwork exists wins. */
    private fun resolveRuleTheme(config: BridgeConfig): String? {
        for (rule in config.rules) {
            if (!rule.enabled) continue
            val designId = when (rule.trigger) {
                "dark_mode" -> if (isNightMode()) rule.theme else null
                "schedule", "schedule_weekend" -> if (inScheduleWindow(rule)) rule.theme else null
                "daily_rotate" -> if (rule.themes.isNotEmpty()) {
                    val index = (LocalDate.now().toEpochDay() % rule.themes.size).toInt()
                    rule.themes[index]
                } else null
                "charging" -> if (isCharging()) rule.theme else null
                "low_battery" -> if (batteryLevel() in 0..LOW_BATTERY_THRESHOLD) rule.theme else null
                else -> null
            } ?: continue
            val spec = config.designs[designId] ?: continue
            val hash = ArtworkKeys.artworkHash(designId, spec.updatedAt, null, spec.accentFromCard)
            bridge.artworkFileUri(hash)?.let { return it }
        }
        return null
    }

    private fun inScheduleWindow(rule: SkinRule): Boolean {
        val windows = rule.windows.mapNotNull { raw ->
            val parts = raw.split('-')
            val start = parts.getOrNull(0)?.toIntOrNull()
            val end = parts.getOrNull(1)?.toIntOrNull()
            if (start != null && end != null) start to end else null
        }.ifEmpty {
            if (rule.startMinute >= 0 && rule.endMinute >= 0) listOf(rule.startMinute to rule.endMinute) else emptyList()
        }
        if (windows.isEmpty()) return false
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        for ((start, end) in windows) {
            val crossesMidnight = start > end
            val inWindow = if (!crossesMidnight) now >= start && now < end else now >= start || now < end
            if (!inWindow) continue
            // A window that crosses midnight belongs to the weekday it started on.
            val dayOfWeek = if (crossesMidnight && now < end) {
                Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.get(Calendar.DAY_OF_WEEK)
            } else {
                cal.get(Calendar.DAY_OF_WEEK)
            }
            val bitIndex = (dayOfWeek + 5) % 7 // Mon=0 … Sun=6
            if ((rule.daysMask shr bitIndex) and 1 == 1) return true
        }
        return false
    }

    /** Records the outcome of one resolve call and flushes counters when due. */
    private fun counted(result: String?, url: String): String? {
        val now = System.currentTimeMillis()
        var flush = false
        synchronized(counterLock) {
            resolveCount++
            if (result != null) {
                hitCount++
                lastResolve = url.take(160)
            }
            if (resolveCount % STATUS_FLUSH_INTERVAL == 0 || (result != null && now - lastFlushAt > STATUS_FLUSH_MIN_MS)) {
                lastFlushAt = now
                flush = true
            }
        }
        // Status writes go through the same single background writer as seen.json so the
        // image-loading thread never waits on status.json I/O.
        if (flush) seenWriter.execute { flushCounters() }
        return result
    }

    private fun flushCounters() {
        val resolves: Int
        val hits: Int
        val last: String
        synchronized(counterLock) {
            resolves = resolveCount - flushedResolve
            hits = hitCount - flushedHit
            last = lastResolve
        }
        if (resolves <= 0 && hits <= 0) return
        // Add the delta to whatever status.json already holds: counters written by a previous
        // Wallet process (or the install step) must not be overwritten with this process's totals.
        val written = runCatching {
            bridge.updateStatus {
                it.copy(
                    resolveCount = it.resolveCount + resolves,
                    hitCount = it.hitCount + hits,
                    lastResolve = if (hits > 0 && last.isNotEmpty()) last else it.lastResolve,
                )
            }
        }.getOrDefault(false)
        // Only advance the flushed baseline after a successful write so a failed flush is retried.
        if (written) {
            synchronized(counterLock) {
                flushedResolve += resolves
                flushedHit += hits
            }
        }
    }

    private fun currentConfig(): BridgeConfig {
        val stamp = bridge.configStamp()
        val cached = cachedConfig
        if (cached != null && stamp != null && stamp == cachedStamp) return cached
        // A file that exists but cannot be read or parsed returns null: keep serving the last good
        // snapshot and retry on the next call instead of caching the empty fallback.
        val fresh = bridge.readConfigOrNull() ?: return cached ?: BridgeConfig()
        cachedConfig = fresh
        cachedStamp = stamp
        return fresh
    }

    private fun recordSeen(url: String, key: String, context: String) {
        val now = System.currentTimeMillis()
        val dedupeKey = "$key|$context"
        synchronized(recentSeen) {
            val last = recentSeen[dedupeKey]
            if (last != null && now - last < SEEN_COOLDOWN_MS) return
            recentSeen[dedupeKey] = now
            if (recentSeen.size > 256) {
                val iterator = recentSeen.entries.iterator()
                while (iterator.hasNext() && recentSeen.size > 128) {
                    val entry = iterator.next()
                    if (now - entry.value > SEEN_COOLDOWN_MS) iterator.remove() else break
                }
            }
        }
        val entry = SeenEntry(url = url, sha256 = key, context = context, seenAt = now)
        seenWriter.execute {
            runCatching {
                bridge.appendSeen(entry)
                if (++seenWrites % SEEN_COMPACT_INTERVAL == 0) bridge.compactSeen()
            }
        }
    }

    private companion object {
        /** Built-in design used by "auto-skin new cards"; ArtworkCoordinator publishes this id. */
        const val FALLBACK_DESIGN_ID = "builtin_gradient"
        const val KEY_CACHE_SIZE = 256
        const val SEEN_COOLDOWN_MS = 10 * 60 * 1000L
        const val SEEN_COMPACT_INTERVAL = 64
        const val STATUS_FLUSH_INTERVAL = 16
        const val STATUS_FLUSH_MIN_MS = 3000L
        const val BATTERY_WARN_INTERVAL_MS = 10 * 60 * 1000L
        const val LOW_BATTERY_THRESHOLD = 20
    }
}
