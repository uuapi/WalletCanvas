package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.model.SkinRule
import com.uuapi.walletcanvas.core.model.StatusInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.json.JSONObject
import org.junit.rules.TemporaryFolder
import java.io.File

class BridgeStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File
    private lateinit var bridge: BridgeStore

    @Before fun setUp() {
        dir = tmp.newFolder("bridge")
        bridge = BridgeStore(BridgeStore.LocalFs(), dir.absolutePath)
    }

    private fun sampleConfig() = BridgeConfig(
        version = 3,
        globalMode = "demo",
        activeTheme = "night",
        privacyColor = 0xFF112233.toInt(),
        cards = mapOf(
            "card-a" to CardDesign(
                cardKey = "card-a",
                listDesignId = "d1",
                tapDesignId = "d2",
                enabled = true,
                revision = 7L,
                tag = "主力",
                history = listOf("d1|d2", "d2|null"),
                hidden = true,
                rotateDesignIds = listOf("d1", "d2"),
            ),
            "card-b" to CardDesign(cardKey = "card-b", listDesignId = "d1", enabled = false),
        ),
        designs = mapOf(
            "d1" to DesignSpec(
                id = "d1",
                name = "渐变",
                templateId = "gradient",
                sourcePath = "/tmp/src.png",
                layers = listOf(
                    LayerSpec(
                        name = "title", visible = true, x = 0.1f, y = 0.2f, scale = 1.5f, alpha = 0.8f,
                        kind = "text", text = "Hello", color = 0xFFFFFFFF.toInt(), size = 0.08f, bold = true,
                        shadow = true, align = "center", typeface = "serif", rotation = 12.5f, imagePath = "/tmp/sticker.png",
                    ),
                ),
                brightness = 1.25f,
                shade = 0.2f,
                showCardName = true,
                cardName = "招商银行",
                preserveOriginalBadge = true,
                originalPath = "/tmp/orig.png",
                tintColor = 0x80123456.toInt(),
                accentFromCard = true,
                gradientStart = 0xFF102030.toInt(),
                gradientEnd = 0xFF405060.toInt(),
                gradientAngle = 30f,
                mosaicRects = listOf(MosaicRect(0.1f, 0.2f, 0.3f, 0.4f)),
                photoRotation = 90,
                photoFlip = true,
                shine = true,
                borderColor = 0xFFABCDEF.toInt(),
                borderWidth = 0.02f,
                badgeTopFraction = 0.3f,
                badgeRegion = MosaicRect(0.05f, 0.04f, 0.42f, 0.2f),
                updatedAt = 123456789L,
            ),
        ),
        autoSkinNewCards = true,
        autoImageLoaderHook = false,
        rules = listOf(
            SkinRule(
                trigger = "schedule",
                theme = "d1",
                enabled = true,
                startMinute = 1320,
                endMinute = 420,
                themes = listOf("d1", "d2"),
                daysMask = 31,
                windows = listOf("1320-420", "600-700"),
            ),
        ),
        hookSignatures = listOf(
            HookSignatureSpec("com.example.ImageLoader", "load", listOf("java.lang.String"), 0, "arg", true, "list"),
            HookSignatureSpec("android.net.Uri", "parse", listOf("java.lang.String"), 0, "observe", true, "observe"),
        ),
    )

    @Test fun config_json_round_trip_preserves_every_field() {
        val config = sampleConfig()
        assertTrue(bridge.writeConfig(config))
        assertEquals(config, bridge.readConfig())
    }

    @Test fun design_without_badge_region_reads_as_null() {
        val o = JSONObject().apply { put("id", "d"); put("name", "n") }
        assertNull(BridgeStore.designFromJson(o).badgeRegion)
    }

    @Test fun design_badge_region_is_normalized_when_read() {
        val o = JSONObject().apply {
            put("id", "d"); put("name", "n")
            put("badgeRegion", JSONObject().apply {
                put("x", 0.95); put("y", -0.2); put("w", 0.4); put("h", 0.01)
            })
        }
        val region = BridgeStore.designFromJson(o).badgeRegion
        assertNotNull(region)
        assertEquals(0.6f, region!!.x, 1e-4f)
        assertEquals(0f, region.y, 1e-4f)
        assertEquals(0.4f, region.w, 1e-4f)
        assertEquals(0.06f, region.h, 1e-4f)
    }

    @Test fun status_json_round_trip_preserves_every_field() {
        val status = StatusInfo(
            state = "active",
            walletVersion = "LSPosed 2.2.3",
            hookSites = 4,
            replaceSites = 3,
            lastUpdate = 1700000000000L,
            message = "已挂载 3 个卡面入口",
            resolveCount = 42,
            hitCount = 17,
            lastResolve = "file:///tmp/a.png",
            suggestedSites = listOf(HookSignatureSpec("com.example.A", "a", listOf("java.lang.String"), 0, "arg", true, "list")),
            autoSites = listOf(HookSignatureSpec("com.example.B", "b", listOf("java.lang.Object"), 0, "arg", true, "auto")),
        )
        assertTrue(bridge.writeStatus(status))
        assertEquals(status, bridge.readStatus())
    }

    @Test fun ui_snapshot_reads_config_status_and_seen_through_the_batch_api() {
        val config = sampleConfig()
        bridge.writeConfig(config)
        val status = StatusInfo(state = "active", hookSites = 3, replaceSites = 2, message = "ok")
        bridge.writeStatus(status)
        bridge.appendSeen(SeenEntry("https://lh3.googleusercontent.com/a", "sha-a", "observe", 10L))
        bridge.appendSeen(SeenEntry("https://lh3.googleusercontent.com/b", "sha-b", "list", 20L))

        val counter = CountingFs(BridgeStore.LocalFs())
        val counted = BridgeStore(counter, dir.absolutePath)
        val snapshot = counted.readUiSnapshot(includeSeen = true)

        assertEquals(config, snapshot.config)
        assertEquals(status, snapshot.status)
        assertEquals(listOf("sha-a", "sha-b"), snapshot.seen?.map { it.sha256 })
        assertEquals(1, counter.batchReads)
        assertEquals(0, counter.singleReads)

        val withoutSeen = counted.readUiSnapshot(includeSeen = false)
        assertNull(withoutSeen.seen)
        assertEquals(status, withoutSeen.status)
        assertEquals(2, counter.batchReads)
        assertEquals(listOf(dir.absolutePath + "/config.json", dir.absolutePath + "/status.json"), counter.lastBatch)
    }

    @Test fun ui_snapshot_falls_back_to_defaults_when_the_batch_fails() {
        val failing = CountingFs(BridgeStore.LocalFs(), failBatch = true)
        val snapshot = BridgeStore(failing, dir.absolutePath).readUiSnapshot(includeSeen = true)
        assertEquals(BridgeConfig(), snapshot.config)
        assertEquals(StatusInfo(), snapshot.status)
        assertEquals(emptyList<SeenEntry>(), snapshot.seen)
        assertTrue(failing.singleReads > 0)
    }

    @Test fun unreadable_config_reads_as_null_while_a_missing_one_reads_as_defaults() {
        assertEquals(BridgeConfig(), bridge.readConfigOrNull())
        File(dir, "config.json").writeText("{ broken")
        assertNull(bridge.readConfigOrNull())
        assertEquals(BridgeConfig(), bridge.readConfig())
    }

    @Test fun read_failure_on_an_existing_config_does_not_look_like_first_run() {
        bridge.writeConfig(sampleConfig())
        val local = BridgeStore.LocalFs()
        val failing = object : BridgeStore.Fs by local {
            override fun readText(path: String): String? =
                if (path.endsWith("config.json")) null else local.readText(path)
            // Class delegation would route the batch call to the real backend, bypassing the fault.
            override fun readTexts(paths: List<String>): List<String?>? = paths.map { readText(it) }
        }
        val broken = BridgeStore(failing, dir.absolutePath)
        assertNull(broken.readConfigOrNull())
        assertFalse(broken.readUiSnapshot(includeSeen = false).configHealthy)
    }

    @Test fun ui_snapshot_flags_files_that_exist_but_cannot_be_parsed() {
        File(dir, "config.json").writeText("{ broken")
        File(dir, "status.json").writeText("{ broken")
        val snapshot = bridge.readUiSnapshot(includeSeen = true)
        assertFalse(snapshot.configHealthy)
        assertFalse(snapshot.statusHealthy)
        assertTrue(snapshot.seenHealthy)
        assertEquals(BridgeConfig(), snapshot.config)
        assertEquals(StatusInfo(), snapshot.status)

        val fresh = BridgeStore(BridgeStore.LocalFs(), tmp.newFolder("fresh").absolutePath).readUiSnapshot(includeSeen = true)
        assertTrue(fresh.configHealthy)
        assertTrue(fresh.statusHealthy)
        assertTrue(fresh.seenHealthy)
    }

    @Test fun ui_snapshot_treats_empty_strings_for_missing_files_as_a_healthy_first_run() {
        val local = BridgeStore.LocalFs()
        val emptyForMissing = object : BridgeStore.Fs by local {
            override fun readText(path: String): String? = local.readText(path) ?: ""
            override fun readTexts(paths: List<String>): List<String?>? = paths.map { readText(it) }
        }
        val fresh = BridgeStore(emptyForMissing, tmp.newFolder("empty-first-run").absolutePath)
        val snapshot = fresh.readUiSnapshot(includeSeen = true)
        assertTrue(snapshot.configHealthy)
        assertTrue(snapshot.statusHealthy)
        assertTrue(snapshot.seenHealthy)
        assertEquals(BridgeConfig(), snapshot.config)
        assertEquals(StatusInfo(), snapshot.status)
        assertEquals(emptyList<SeenEntry>(), snapshot.seen)
    }

    @Test fun ui_snapshot_treats_an_unreachable_backend_as_unhealthy() {
        val local = BridgeStore.LocalFs()
        val unreachable = object : BridgeStore.Fs by local {
            override fun isReachable(): Boolean = false
            override fun readText(path: String): String? = null
            override fun readTexts(paths: List<String>): List<String?>? = null
            override fun exists(path: String): Boolean = false
        }
        val snapshot = BridgeStore(unreachable, tmp.newFolder("unreachable").absolutePath).readUiSnapshot(includeSeen = true)
        assertFalse(snapshot.configHealthy)
        assertFalse(snapshot.statusHealthy)
        assertFalse(snapshot.seenHealthy)
    }

    @Test fun ui_snapshot_marks_seen_unhealthy_when_any_line_is_malformed() {
        bridge.writeConfig(sampleConfig())
        bridge.writeStatus(StatusInfo(state = "active"))
        bridge.appendSeen(SeenEntry("https://example.com/1.png", "sha-1", "observe", 1L))
        File(dir, "seen.json").appendText("not json\n")
        val snapshot = bridge.readUiSnapshot(includeSeen = true)
        assertTrue(snapshot.configHealthy)
        assertTrue(snapshot.statusHealthy)
        assertFalse(snapshot.seenHealthy)
        assertEquals(listOf("sha-1"), snapshot.seen?.map { it.sha256 })
    }

    @Test fun compact_seen_rewrites_to_the_newest_entries_once_over_twice_keep() {
        for (i in 1..25) bridge.appendSeen(SeenEntry("https://example.com/$i.png", "sha-$i", "observe", i.toLong()))
        bridge.compactSeen(keep = 10)
        val urls = bridge.readSeen().map { it.url }
        assertEquals((16..25).map { "https://example.com/$it.png" }, urls)

        // At or below 2x keep nothing is rewritten.
        bridge.compactSeen(keep = 13)
        assertEquals(10, bridge.readSeen().size)
    }

    @Test fun read_seen_honours_limit_and_skips_broken_lines() {
        bridge.appendSeen(SeenEntry("https://example.com/1.png", "sha-1", "observe", 1L))
        File(dir, "seen.json").appendText("not json\n")
        bridge.appendSeen(SeenEntry("https://example.com/2.png", "sha-2", "list", 2L))
        assertEquals(listOf("sha-1", "sha-2"), bridge.readSeen().map { it.sha256 })
        assertEquals(listOf("sha-2"), bridge.readSeen(limit = 1).map { it.sha256 })
        assertEquals("list", bridge.readSeen(limit = 1).single().context)
    }

    @Test fun auto_hooks_cache_round_trips_sites_and_wallet_stamp() {
        val sites = listOf(
            HookSignatureSpec("com.example.Loader", "setModel", listOf("java.lang.Object"), 0, "arg", true, "auto"),
            HookSignatureSpec("com.example.Loader", "setUrl", listOf("java.lang.String"), 0, "arg", true, "auto"),
        )
        assertNull(bridge.readAutoHooksCache())
        assertTrue(bridge.writeAutoHooks(sites, "wallet.apk:100:200"))
        assertEquals(BridgeStore.AutoHooksCache(sites, "wallet.apk:100:200"), bridge.readAutoHooksCache())
    }

    @Test fun auto_hooks_cache_keeps_an_empty_negative_result_for_the_same_build() {
        assertTrue(bridge.writeAutoHooks(emptyList(), "wallet.apk:100:200"))
        val cache = bridge.readAutoHooksCache()
        assertNotNull(cache)
        assertEquals(emptyList<HookSignatureSpec>(), cache?.sites)
        assertEquals("wallet.apk:100:200", cache?.walletStamp)
    }

    @Test fun auto_hooks_cache_rejects_older_versions_and_reads_missing_stamp_as_null() {
        val file = File(dir, "auto-hooks.json")
        file.writeText("""{"version":2,"sites":[]}""")
        assertNull(bridge.readAutoHooksCache())
        file.writeText("""{"version":3,"sites":[]}""")
        val cache = bridge.readAutoHooksCache()
        assertEquals(emptyList<HookSignatureSpec>(), cache?.sites)
        assertNull(cache?.walletStamp)
    }

    @Test fun artwork_uri_is_cached_until_the_file_changes() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02)
        val artwork = File(dir, "artworks/abc.png")
        assertNull(bridge.artworkFileUri("abc"))
        artwork.parentFile?.mkdirs()
        artwork.writeBytes(png)
        val expected = "file://${dir.absolutePath}/artworks/abc.png"
        assertEquals(expected, bridge.artworkFileUri("abc"))
        // Same stamp: cached verdict is reused without re-reading the header.
        assertEquals(expected, bridge.artworkFileUri("abc"))
        // Replaced by a non-PNG of a different size: stamp changes and the verdict flips.
        artwork.writeText("truncated")
        assertNull(bridge.artworkFileUri("abc"))
        artwork.writeBytes(png)
        assertEquals(expected, bridge.artworkFileUri("abc"))
        artwork.delete()
        assertNull(bridge.artworkFileUri("abc"))
    }

    @Test fun named_artwork_uri_serves_special_files() {
        val special = File(dir, "artworks/__privacy.png")
        special.parentFile?.mkdirs()
        special.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        assertEquals("file://${dir.absolutePath}/artworks/__privacy.png", bridge.artworkUri("__privacy.png"))
        assertNull(bridge.artworkUri("__demo.png"))
    }

    @Test fun png_uri_absolute_and_validity_agree() {
        val png = File(dir, "abs.png")
        png.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        assertTrue(bridge.isValidPngAbsolute(png.absolutePath))
        assertEquals("file://${png.absolutePath}", bridge.pngUriAbsolute(png.absolutePath))
        assertFalse(bridge.isValidPngAbsolute(File(dir, "missing.png").absolutePath))
    }

    /** Delegating Fs that records how reads were issued. */
    private class CountingFs(private val delegate: BridgeStore.Fs, private val failBatch: Boolean = false) : BridgeStore.Fs by delegate {
        var batchReads = 0
        var singleReads = 0
        var lastBatch: List<String> = emptyList()
        override fun readText(path: String): String? {
            singleReads++
            return delegate.readText(path)
        }
        override fun readTexts(paths: List<String>): List<String?>? {
            batchReads++
            lastBatch = paths
            return if (failBatch) null else delegate.readTexts(paths)
        }
    }
}
