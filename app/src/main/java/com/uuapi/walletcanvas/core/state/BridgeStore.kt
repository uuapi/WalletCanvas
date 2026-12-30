package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.artwork.BadgeRegionMath
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.model.SkinRule
import com.uuapi.walletcanvas.core.model.StatusInfo
import com.uuapi.walletcanvas.core.root.RootShell
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Bump when the probe heuristics change so stale auto-hooks.json caches are re-scanned. */
private const val AUTO_HOOKS_VERSION = 3

private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/** Single implementation of the four-file cross-process bridge (config / seen / status / artworks).
 *  Hook side uses LocalFs; app side uses RootFs. Neither side duplicates business logic. */
class BridgeStore(private val fs: Fs, private val baseDir: String = RootShell.BRIDGE_DIR) {
    interface Fs {
        fun exists(path: String): Boolean
        fun readText(path: String): String?
        fun writeText(path: String, content: String): Boolean
        /** Writes binary content given as Base64 text (artwork PNG files). */
        fun writeBase64(path: String, base64: String): Boolean
        fun appendText(path: String, content: String): Boolean
        /** Cheap change token for cache invalidation; null when the file does not exist. */
        fun stamp(path: String): String?
        /** True when the file exists and starts with the 8-byte PNG signature. */
        fun isValidPng(path: String): Boolean
        /** Entry names directly inside [dir]; empty when the directory does not exist. */
        fun list(dir: String): List<String>
        fun delete(path: String): Boolean
        /**
         * Reads several files in one round trip when the backend supports it. One entry per
         * path; null when that file is missing. Returns null when the batch itself failed.
         */
        fun readTexts(paths: List<String>): List<String?>? = paths.map { readText(it) }
        /** False when the backend itself is unavailable (root denied, su failure), not just empty. */
        fun isReachable(): Boolean
    }

    class LocalFs : Fs {
        override fun isReachable(): Boolean = true
        override fun exists(path: String): Boolean = File(path).isFile
        override fun readText(path: String): String? = runCatching { File(path).readText(Charsets.UTF_8) }.getOrNull()

        /** Writes via a temp file in the same directory + rename so readers never see a partial file. */
        private fun writeAtomic(path: String, bytes: ByteArray): Boolean {
            val f = File(path)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, "${f.name}.tmp.${System.nanoTime()}")
            tmp.writeBytes(bytes)
            if (tmp.renameTo(f)) return true
            f.delete()
            if (tmp.renameTo(f)) return true
            tmp.delete()
            return false
        }

        override fun writeText(path: String, content: String): Boolean = runCatching {
            writeAtomic(path, content.toByteArray(Charsets.UTF_8))
        }.getOrDefault(false)
        override fun writeBase64(path: String, base64: String): Boolean = runCatching {
            writeAtomic(path, java.util.Base64.getDecoder().decode(base64))
        }.getOrDefault(false)
        override fun appendText(path: String, content: String): Boolean = runCatching {
            val f = File(path)
            f.parentFile?.mkdirs()
            f.appendText(content, Charsets.UTF_8)
            true
        }.getOrDefault(false)
        override fun stamp(path: String): String? = runCatching {
            val f = File(path)
            if (f.isFile) "${f.lastModified()}:${f.length()}" else null
        }.getOrNull()
        override fun isValidPng(path: String): Boolean = runCatching {
            val f = File(path)
            val head = ByteArray(8)
            var read = 0
            if (f.isFile) {
                f.inputStream().use { input ->
                    while (read < 8) {
                        val n = input.read(head, read, 8 - read)
                        if (n < 0) break
                        read += n
                    }
                }
            }
            read == 8 && head.contentEquals(PNG_MAGIC)
        }.getOrDefault(false)
        override fun list(dir: String): List<String> = File(dir).list()?.toList() ?: emptyList()
        override fun delete(path: String): Boolean = runCatching { File(path).delete() }.getOrDefault(false)
    }

    class RootFs : Fs {
        override fun isReachable(): Boolean = runCatching { RootShell.hasRoot() }.getOrDefault(false)
        override fun exists(path: String): Boolean = RootShell.run("test -f '$path'").ok
        override fun readText(path: String): String? {
            val r = RootShell.run("cat '$path'")
            return if (r.ok) r.stdout else null
        }
        override fun writeText(path: String, content: String): Boolean =
            RootShell.writeText(path, content).ok
        override fun writeBase64(path: String, base64: String): Boolean =
            RootShell.writeBase64(path, base64).ok
        override fun appendText(path: String, content: String): Boolean =
            RootShell.appendText(path, content).ok
        override fun stamp(path: String): String? {
            val r = RootShell.run("stat -c '%Y:%s' '$path' 2>/dev/null")
            return if (r.ok) r.stdout.trim().ifBlank { null } else null
        }
        override fun isValidPng(path: String): Boolean = RootShell.isPng(path)
        override fun list(dir: String): List<String> = RootShell.list(dir)
        override fun delete(path: String): Boolean = RootShell.delete(path).ok
        override fun readTexts(paths: List<String>): List<String?>? = RootShell.readTexts(paths)
    }

    private fun path(name: String) = "$baseDir/$name"

    /** A consistent UI read: config/status and optionally seen, fetched in one root round trip.
     *  The `*Healthy` flags are false when a file exists but could not be read or parsed; a
     *  genuinely missing file is healthy and yields the defaults. */
    data class UiSnapshot(
        val config: BridgeConfig,
        val status: StatusInfo,
        val seen: List<SeenEntry>?,
        val configHealthy: Boolean = true,
        val statusHealthy: Boolean = true,
        val seenHealthy: Boolean = true,
    )

    fun readUiSnapshot(includeSeen: Boolean): UiSnapshot {
        val names = if (includeSeen) listOf("config.json", "status.json", "seen.json") else listOf("config.json", "status.json")
        val paths = names.map { path(it) }
        val texts = fs.readTexts(paths) ?: names.map { fs.readText(it) }
        val rawConfig = texts.getOrNull(0)
        val config = rawConfig?.takeIf { it.isNotBlank() }?.let { parseConfig(it) }
        val rawStatus = texts.getOrNull(1)
        val status = rawStatus?.takeIf { it.isNotBlank() }?.let { parseStatus(it) }
        val rawSeen = if (includeSeen) texts.getOrNull(2) else null
        val seenParsed = if (includeSeen) rawSeen?.let { parseSeenChecked(it) } else null
        // Only pay for the extra root probe when a raw value came back empty handed.
        val reachable by lazy { fs.isReachable() }
        // A missing file is normal on first run; a file that exists but came back unreadable or
        // unparseable must not be mistaken for an empty one by the screens. An empty string is
        // treated like null (some backends report a missing file that way), and an unreachable
        // backend is never healthy even though its exists() probe also comes back false.
        fun healthy(raw: String?, parsed: Boolean, i: Int): Boolean =
            if (raw.isNullOrBlank()) reachable && !fs.exists(paths[i]) else parsed
        val seenHealthy = if (!includeSeen) {
            true
        } else if (rawSeen == null) {
            reachable && !fs.exists(paths[2])
        } else {
            seenParsed?.second == true
        }
        return UiSnapshot(
            config = config ?: BridgeConfig(),
            status = status ?: StatusInfo(),
            seen = seenParsed?.first.orEmpty().let { if (includeSeen) it else null },
            configHealthy = healthy(rawConfig, config != null, 0),
            statusHealthy = healthy(rawStatus, status != null, 1),
            seenHealthy = seenHealthy,
        )
    }

    fun readConfig(): BridgeConfig = readConfigOrNull() ?: BridgeConfig()

    /**
     * Like [readConfig], but returns null when the config file exists yet could not be read or
     * parsed. The defaults come back only when the file is genuinely absent (first run), so
     * read-modify-write callers never replace the user's designs and mappings with an empty
     * config after a transient root/read failure or a corrupted file.
     */
    fun readConfigOrNull(): BridgeConfig? {
        val p = path("config.json")
        val raw = fs.readText(p)
        if (raw != null) return parseConfig(raw)
        return if (fs.exists(p)) null else BridgeConfig()
    }

    fun writeConfig(config: BridgeConfig): Boolean =
        fs.writeText(path("config.json"), configToJson(config).toString(2))

    fun writeStatus(status: StatusInfo): Boolean =
        fs.writeText(path("status.json"), statusToJson(status).toString(2))

    /** Read-modify-write helper used by the hook to update counters without clobbering state.
     *  Serialized on a process-wide lock so parallel hooks (status install, counter flush,
     *  suggestion capture) cannot lose each other's updates. */
    fun updateStatus(transform: (StatusInfo) -> StatusInfo): Boolean = synchronized(StatusLock) {
        val current = readStatus()
        writeStatus(transform(current))
    }

    fun readStatus(): StatusInfo = fs.readText(path("status.json"))?.let { parseStatus(it) } ?: StatusInfo()

    internal fun parseConfig(raw: String): BridgeConfig? =
        runCatching { configFromJson(JSONObject(raw)) }.getOrNull()

    private fun parseStatus(raw: String): StatusInfo? =
        runCatching { statusFromJson(JSONObject(raw)) }.getOrNull()

    private fun parseSeen(raw: String, limit: Int = Int.MAX_VALUE): List<SeenEntry> =
        parseSeenChecked(raw, limit).first

    /** Also reports whether every non-blank line parsed, so the cards tab can warn about gaps. */
    private fun parseSeenChecked(raw: String, limit: Int = Int.MAX_VALUE): Pair<List<SeenEntry>, Boolean> {
        var healthy = true
        val entries = raw.lineSequence().mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            runCatching {
                val o = JSONObject(line)
                SeenEntry(
                    url = o.optString("url"),
                    sha256 = o.optString("sha256"),
                    context = o.optString("context", "unknown"),
                    seenAt = o.optLong("seenAt"),
                )
            }.getOrElse {
                healthy = false
                null
            }
        }.toList().takeLast(limit)
        return entries to healthy
    }

    /** Result of the structural probe, valid for the Wallet build identified by [walletStamp].
     *  An empty [sites] list with a stamp is a negative cache: that build was probed and no site matched. */
    data class AutoHooksCache(val sites: List<HookSignatureSpec>, val walletStamp: String?)

    /** Image-request setters discovered by the structural probe; cached so later launches do
     *  not have to re-read the dex files. Null when absent or written by an older probe version. */
    fun readAutoHooksCache(): AutoHooksCache? {
        val raw = fs.readText(path("auto-hooks.json")) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            if (root.optInt("version") != AUTO_HOOKS_VERSION) return null
            val arr = root.optJSONArray("sites") ?: return null
            val list = mutableListOf<HookSignatureSpec>()
            for (i in 0 until arr.length()) list += signatureFromJson(arr.getJSONObject(i))
            AutoHooksCache(list, root.optString("walletStamp").ifBlank { null })
        }.getOrNull()
    }

    fun writeAutoHooks(sites: List<HookSignatureSpec>, walletStamp: String?): Boolean {
        val json = JSONObject().apply {
            put("version", AUTO_HOOKS_VERSION)
            put("walletStamp", walletStamp ?: "")
            put("sites", JSONArray().apply { sites.forEach { put(signatureToJson(it)) } })
        }
        return fs.writeText(path("auto-hooks.json"), json.toString(2))
    }

    fun appendSeen(entry: SeenEntry) {
        val line = JSONObject().apply {
            put("url", entry.url)
            put("sha256", entry.sha256)
            put("context", entry.context)
            put("seenAt", entry.seenAt)
        }.toString()
        fs.appendText(path("seen.json"), line + "\n")
    }

    fun readSeen(limit: Int = 300): List<SeenEntry> =
        fs.readText(path("seen.json"))?.let { parseSeen(it, limit) } ?: emptyList()

    fun artworkFileUri(hash: String): String? = cachedPngUri(path("artworks/$hash.png"))

    /** file:// URI of a named artwork under artworks/ (e.g. "__privacy.png"); null when absent or not a PNG. */
    fun artworkUri(fileName: String): String? = cachedPngUri(path("artworks/$fileName"))

    /** Like [isValidPngAbsolute], but returns a file:// URI and caches the verdict by file stamp. */
    fun pngUriAbsolute(absolutePath: String): String? = cachedPngUri(absolutePath)

    private fun cachedPngUri(absolutePath: String): String? {
        val stamp = fs.stamp(absolutePath)
        if (stamp == null) {
            pngUris.remove(absolutePath)
            return null
        }
        pngUris[absolutePath]?.let { (cachedStamp, uri) -> if (cachedStamp == stamp) return uri }
        val uri = if (fs.isValidPng(absolutePath)) "file://$absolutePath" else null
        pngUris[absolutePath] = stamp to uri
        return uri
    }

    fun writeArtworkBase64(hash: String, base64: String): Boolean =
        writeArtworkRaw("$hash.png", base64)

    /** Artwork payload is Base64 PNG text; it is decoded on write so the .png holds real PNG bytes. */
    fun writeArtworkRaw(fileName: String, base64: String): Boolean =
        fs.writeBase64(path("artworks/$fileName"), base64)

    fun existsAbsolute(absolutePath: String): Boolean = fs.exists(absolutePath)

    /** True when [absolutePath] exists and is a real PNG (guards against truncated writes). */
    fun isValidPngAbsolute(absolutePath: String): Boolean = fs.isValidPng(absolutePath)

    fun listAbsolute(dir: String): List<String> = fs.list(dir)

    fun deleteAbsolute(absolutePath: String): Boolean = fs.delete(absolutePath)

    fun configStamp(): String? = fs.stamp(path("config.json"))

    /**
     * Keeps seen.json bounded: once it holds more than twice [keep] lines it is rewritten to the
     * newest [keep] entries. Called periodically by the hook process, never on every lookup.
     */
    fun compactSeen(keep: Int = 300) {
        val raw = fs.readText(path("seen.json")) ?: return
        val lines = raw.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.size <= keep * 2) return
        fs.writeText(path("seen.json"), lines.takeLast(keep).joinToString("\n", postfix = "\n"))
    }

    /** Empties seen.json (used by the status page's clear action). */
    fun clearSeen(): Boolean = fs.writeText(path("seen.json"), "")

    /** PNG validation results keyed by absolute path; re-checked only when the file stamp changes. */
    private val pngUris = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String?>>()

    companion object {
        /** Guards read-modify-write of status.json across all BridgeStore instances in a process. */
        private val StatusLock = Any()

        fun configToJson(c: BridgeConfig): JSONObject = JSONObject().apply {
            put("version", c.version)
            put("globalMode", c.globalMode)
            put("activeTheme", c.activeTheme)
            put("privacyColor", c.privacyColor)
            put("autoSkinNewCards", c.autoSkinNewCards)
            put("autoImageLoaderHook", c.autoImageLoaderHook)
            put("cards", JSONObject().apply {
                c.cards.forEach { (k, v) -> put(k, JSONObject().apply {
                    put("listDesignId", v.listDesignId)
                    put("tapDesignId", v.tapDesignId)
                    put("enabled", v.enabled)
                    put("revision", v.revision)
                    put("tag", v.tag)
                    put("history", JSONArray(v.history))
                    put("hidden", v.hidden)
                    put("rotateDesignIds", JSONArray(v.rotateDesignIds))
                }) }
            })
            put("designs", JSONObject().apply {
                c.designs.forEach { (k, v) -> put(k, designToJson(v)) }
            })
            put("rules", JSONArray().apply {
                c.rules.forEach { r -> put(JSONObject().apply {
                    put("trigger", r.trigger); put("theme", r.theme); put("enabled", r.enabled)
                    put("startMinute", r.startMinute); put("endMinute", r.endMinute)
                    put("themes", JSONArray(r.themes))
                    put("daysMask", r.daysMask)
                    put("windows", JSONArray(r.windows))
                }) }
            })
            put("hookSignatures", JSONArray().apply {
                c.hookSignatures.forEach { put(signatureToJson(it)) }
            })
        }

        fun configFromJson(o: JSONObject): BridgeConfig {
            val cards = mutableMapOf<String, CardDesign>()
            o.optJSONObject("cards")?.let { obj ->
                obj.keys().forEach { key ->
                    val v = obj.getJSONObject(key)
                    val history = mutableListOf<String>()
                    v.optJSONArray("history")?.let { ha -> for (i in 0 until ha.length()) history += ha.getString(i) }
                    val rotate = mutableListOf<String>()
                    v.optJSONArray("rotateDesignIds")?.let { ra -> for (i in 0 until ra.length()) rotate += ra.getString(i) }
                    cards[key] = CardDesign(
                        cardKey = key,
                        listDesignId = v.optString("listDesignId").ifBlank { null },
                        tapDesignId = v.optString("tapDesignId").ifBlank { null },
                        enabled = v.optBoolean("enabled", true),
                        revision = v.optLong("revision"),
                        tag = v.optString("tag", ""),
                        history = history,
                        hidden = v.optBoolean("hidden", false),
                        rotateDesignIds = rotate,
                    )
                }
            }
            val designs = mutableMapOf<String, DesignSpec>()
            o.optJSONObject("designs")?.let { obj ->
                obj.keys().forEach { key -> designs[key] = designFromJson(obj.getJSONObject(key)) }
            }
            val rules = mutableListOf<SkinRule>()
            o.optJSONArray("rules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.getJSONObject(i)
                    val themes = mutableListOf<String>()
                    v.optJSONArray("themes")?.let { ta -> for (j in 0 until ta.length()) themes += ta.getString(j) }
                    val windows = mutableListOf<String>()
                    v.optJSONArray("windows")?.let { wa -> for (j in 0 until wa.length()) windows += wa.getString(j) }
                    rules += SkinRule(
                        trigger = v.optString("trigger", "dark_mode"),
                        theme = v.optString("theme", "night"),
                        enabled = v.optBoolean("enabled"),
                        startMinute = v.optInt("startMinute", -1),
                        endMinute = v.optInt("endMinute", -1),
                        themes = themes,
                        daysMask = v.optInt("daysMask", 127),
                        windows = windows,
                    )
                }
            }
            val signatures = mutableListOf<HookSignatureSpec>()
            o.optJSONArray("hookSignatures")?.let { arr ->
                for (i in 0 until arr.length()) signatures += signatureFromJson(arr.getJSONObject(i))
            }
            return BridgeConfig(
                version = o.optInt("version", 1),
                globalMode = o.optString("globalMode", "normal"),
                activeTheme = o.optString("activeTheme", "default"),
                privacyColor = o.optInt("privacyColor", 0),
                cards = cards,
                designs = designs,
                autoSkinNewCards = o.optBoolean("autoSkinNewCards"),
                autoImageLoaderHook = o.optBoolean("autoImageLoaderHook", true),
                rules = rules,
                hookSignatures = signatures,
            )
        }

        fun designToJson(d: DesignSpec): JSONObject = JSONObject().apply {
            put("id", d.id); put("name", d.name); put("templateId", d.templateId)
            put("sourcePath", d.sourcePath)
            put("brightness", d.brightness); put("shade", d.shade)
            put("showCardName", d.showCardName); put("cardName", d.cardName)
            put("preserveOriginalBadge", d.preserveOriginalBadge)
            put("originalPath", d.originalPath)
            put("tintColor", d.tintColor)
            put("accentFromCard", d.accentFromCard)
            put("gradientStart", d.gradientStart); put("gradientEnd", d.gradientEnd)
            put("gradientAngle", d.gradientAngle.toDouble())
            put("photoRotation", d.photoRotation); put("photoFlip", d.photoFlip)
            put("shine", d.shine); put("borderColor", d.borderColor)
            put("borderWidth", d.borderWidth.toDouble())
            put("badgeTopFraction", d.badgeTopFraction.toDouble())
            put("badgeRegion", d.badgeRegion?.let { r -> JSONObject().apply {
                put("x", r.x.toDouble()); put("y", r.y.toDouble())
                put("w", r.w.toDouble()); put("h", r.h.toDouble())
            } })
            put("mosaicRects", JSONArray().apply {
                d.mosaicRects.forEach { r -> put(JSONObject().apply {
                    put("x", r.x.toDouble()); put("y", r.y.toDouble())
                    put("w", r.w.toDouble()); put("h", r.h.toDouble())
                }) }
            })
            put("updatedAt", d.updatedAt)
            put("layers", JSONArray().apply {
                d.layers.forEach { l -> put(JSONObject().apply {
                    put("name", l.name); put("visible", l.visible); put("x", l.x)
                    put("y", l.y); put("scale", l.scale); put("alpha", l.alpha)
                    put("kind", l.kind); put("text", l.text); put("color", l.color); put("size", l.size)
                    put("bold", l.bold); put("shadow", l.shadow); put("align", l.align)
                    put("typeface", l.typeface)
                    put("rotation", l.rotation.toDouble()); put("imagePath", l.imagePath)
                }) }
            })
        }

        fun designFromJson(o: JSONObject): DesignSpec {
            val layers = mutableListOf<LayerSpec>()
            o.optJSONArray("layers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.getJSONObject(i)
                    layers += LayerSpec(
                        name = v.optString("name"),
                        visible = v.optBoolean("visible", true),
                        x = v.optDouble("x").toFloat(),
                        y = v.optDouble("y").toFloat(),
                        scale = v.optDouble("scale", 1.0).toFloat(),
                        alpha = v.optDouble("alpha", 1.0).toFloat(),
                        kind = v.optString("kind", "shape"),
                        text = v.optString("text", ""),
                        color = v.optInt("color", -1),
                        size = v.optDouble("size", 0.06).toFloat(),
                        bold = v.optBoolean("bold", true),
                        shadow = v.optBoolean("shadow", false),
                        align = v.optString("align", "left"),
                        typeface = v.optString("typeface", "sans"),
                        rotation = v.optDouble("rotation", 0.0).toFloat(),
                        imagePath = v.optString("imagePath").ifBlank { null },
                    )
                }
            }
            val mosaicRects = mutableListOf<MosaicRect>()
            o.optJSONArray("mosaicRects")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.getJSONObject(i)
                    mosaicRects += MosaicRect(
                        x = v.optDouble("x", 0.55).toFloat(),
                        y = v.optDouble("y", 0.72).toFloat(),
                        w = v.optDouble("w", 0.35).toFloat(),
                        h = v.optDouble("h", 0.12).toFloat(),
                    )
                }
            }
            return DesignSpec(
                id = o.optString("id"),
                name = o.optString("name"),
                templateId = o.optString("templateId", "custom"),
                sourcePath = o.optString("sourcePath").ifBlank { null },
                layers = layers,
                brightness = o.optDouble("brightness", 1.0).toFloat(),
                shade = o.optDouble("shade", 0.0).toFloat(),
                showCardName = o.optBoolean("showCardName"),
                cardName = o.optString("cardName"),
                preserveOriginalBadge = o.optBoolean("preserveOriginalBadge"),
                originalPath = o.optString("originalPath").ifBlank { null },
                tintColor = o.optInt("tintColor", 0),
                accentFromCard = o.optBoolean("accentFromCard"),
                gradientStart = o.optInt("gradientStart", 0),
                gradientEnd = o.optInt("gradientEnd", 0),
                gradientAngle = o.optDouble("gradientAngle", 45.0).toFloat(),
                mosaicRects = mosaicRects,
                photoRotation = o.optInt("photoRotation", 0),
                photoFlip = o.optBoolean("photoFlip", false),
                shine = o.optBoolean("shine", false),
                borderColor = o.optInt("borderColor", 0),
                borderWidth = o.optDouble("borderWidth", 0.0).toFloat(),
                badgeTopFraction = o.optDouble("badgeTopFraction", 0.24).toFloat(),
                badgeRegion = o.optJSONObject("badgeRegion")?.let { r ->
                    BadgeRegionMath.normalize(
                        r.optDouble("x", 0.0).toFloat(),
                        r.optDouble("y", 0.0).toFloat(),
                        r.optDouble("w", 1.0).toFloat(),
                        r.optDouble("h", 0.24).toFloat(),
                    )
                },
                updatedAt = o.optLong("updatedAt"),
            )
        }

        fun statusToJson(s: StatusInfo): JSONObject = JSONObject().apply {
            put("state", s.state); put("walletVersion", s.walletVersion)
            put("hookSites", s.hookSites); put("replaceSites", s.replaceSites)
            put("lastUpdate", s.lastUpdate); put("message", s.message)
            put("resolveCount", s.resolveCount); put("hitCount", s.hitCount)
            put("lastResolve", s.lastResolve)
            put("suggestedSites", JSONArray().apply { s.suggestedSites.forEach { put(signatureToJson(it)) } })
            put("autoSites", JSONArray().apply { s.autoSites.forEach { put(signatureToJson(it)) } })
        }

        fun statusFromJson(o: JSONObject): StatusInfo {
            val suggested = mutableListOf<HookSignatureSpec>()
            o.optJSONArray("suggestedSites")?.let { arr ->
                for (i in 0 until arr.length()) suggested += signatureFromJson(arr.getJSONObject(i))
            }
            val autoSites = mutableListOf<HookSignatureSpec>()
            o.optJSONArray("autoSites")?.let { arr ->
                for (i in 0 until arr.length()) autoSites += signatureFromJson(arr.getJSONObject(i))
            }
            val hookSites = o.optInt("hookSites")
            // Files written before replaceSites existed: assume every mounted site can replace.
            val replaceSites = o.optInt("replaceSites", -1).let { if (it < 0) hookSites else it }
            return StatusInfo(
                state = o.optString("state", "idle"),
                walletVersion = o.optString("walletVersion"),
                hookSites = hookSites,
                replaceSites = replaceSites,
                lastUpdate = o.optLong("lastUpdate"),
                message = o.optString("message"),
                resolveCount = o.optInt("resolveCount"),
                hitCount = o.optInt("hitCount"),
                lastResolve = o.optString("lastResolve"),
                suggestedSites = suggested,
                autoSites = autoSites,
            )
        }

        fun signatureToJson(s: HookSignatureSpec): JSONObject = JSONObject().apply {
            put("className", s.className)
            put("methodName", s.methodName)
            put("parameterTypes", JSONArray(s.parameterTypes))
            put("urlArgIndex", s.urlArgIndex)
            put("replaceMode", s.replaceMode)
            put("enabled", s.enabled)
            put("context", s.context)
        }

        fun signatureFromJson(v: JSONObject): HookSignatureSpec {
            val types = mutableListOf<String>()
            v.optJSONArray("parameterTypes")?.let { ta ->
                for (j in 0 until ta.length()) types += ta.getString(j)
            }
            return HookSignatureSpec(
                className = v.optString("className"),
                methodName = v.optString("methodName"),
                parameterTypes = types,
                urlArgIndex = v.optInt("urlArgIndex"),
                replaceMode = v.optString("replaceMode", "arg"),
                enabled = v.optBoolean("enabled", true),
                context = v.optString("context", ""),
            )
        }
    }
}
