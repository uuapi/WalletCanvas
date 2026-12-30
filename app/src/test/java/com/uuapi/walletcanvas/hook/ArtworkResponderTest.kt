package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SeenEntry
import com.uuapi.walletcanvas.core.model.SkinRule
import com.uuapi.walletcanvas.core.state.BridgeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class ArtworkResponderTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File
    private lateinit var bridge: BridgeStore

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02)

    @Before fun setUp() {
        dir = tmp.newFolder("bridge")
        bridge = BridgeStore(BridgeStore.LocalFs(), dir.absolutePath)
    }

    private fun design(id: String, updatedAt: Long, accent: Boolean = false) =
        DesignSpec(id = id, name = id, templateId = "gradient", updatedAt = updatedAt, accentFromCard = accent)

    private fun hashFor(id: String, updatedAt: Long, cardKey: String? = null, accent: Boolean = false) =
        ArtworkKeys.artworkHash(id, updatedAt, cardKey, accent)

    private fun putArtwork(hash: String) {
        File(dir, "artworks/$hash.png").apply { parentFile?.mkdirs(); writeBytes(png) }
    }

    private fun putSpecial(fileName: String) {
        File(dir, "artworks/$fileName").apply { parentFile?.mkdirs(); writeBytes(png) }
    }

    private fun fileUri(hash: String) = "file://${dir.absolutePath}/artworks/$hash.png"

    private fun specialUri(fileName: String) = "file://${dir.absolutePath}/artworks/$fileName"

    private fun keyOf(url: String) = ArtworkKeys.sha256(ArtworkKeys.canonicalize(url))

    private fun card(list: String? = null, tap: String? = null, enabled: Boolean = true, hidden: Boolean = false, rotate: List<String> = emptyList()) =
        CardDesign(cardKey = "k", listDesignId = list, tapDesignId = tap, enabled = enabled, hidden = hidden, rotateDesignIds = rotate)

    @Test fun list_tap_and_quickdraw_slots_pick_their_designs() {
        val url = "https://lh3.googleusercontent.com/card-list"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "list", tap = "tap")),
                designs = mapOf("list" to design("list", 10), "tap" to design("tap", 20)),
            ),
        )
        putArtwork(hashFor("list", 10))
        putArtwork(hashFor("tap", 20))
        val responder = ArtworkResponder(bridge)
        assertEquals(fileUri(hashFor("list", 10)), responder.resolve(url, "list"))
        assertEquals(fileUri(hashFor("tap", 20)), responder.resolve(url, "tap"))
        assertEquals(fileUri(hashFor("tap", 20)), responder.resolve(url, "quickdraw"))
        assertEquals(fileUri(hashFor("list", 10)), responder.resolve(url))
    }

    @Test fun tap_slot_falls_back_to_the_list_design_when_unset() {
        val url = "https://lh3.googleusercontent.com/card-fallback"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "list")),
                designs = mapOf("list" to design("list", 10)),
            ),
        )
        putArtwork(hashFor("list", 10))
        assertEquals(fileUri(hashFor("list", 10)), ArtworkResponder(bridge).resolve(url, "tap"))
    }

    @Test fun canonical_key_matches_google_size_options_and_drops_volatile_query() {
        val base = "https://lh3.googleusercontent.com/card-abc"
        assertEquals(base, ArtworkKeys.canonicalize("$base=w480"))
        assertEquals(base, ArtworkKeys.canonicalize("$base?token=abc&expires=1"))
        val key = keyOf(base)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d")),
                designs = mapOf("d" to design("d", 5)),
            ),
        )
        putArtwork(hashFor("d", 5))
        val responder = ArtworkResponder(bridge)
        assertEquals(fileUri(hashFor("d", 5)), responder.resolve("$base=w480", "list"))
        assertEquals(fileUri(hashFor("d", 5)), responder.resolve("$base?token=zzz", "list"))
        assertEquals(fileUri(hashFor("d", 5)), responder.resolve(base, "list"))
    }

    @Test fun accent_from_card_mixes_the_card_key_into_the_artwork_hash() {
        val url = "https://lh3.googleusercontent.com/accent"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d")),
                designs = mapOf("d" to design("d", 7, accent = true)),
            ),
        )
        val withKey = hashFor("d", 7, cardKey = key, accent = true)
        assertNotEquals(hashFor("d", 7), withKey)
        putArtwork(withKey)
        assertEquals(fileUri(withKey), ArtworkResponder(bridge).resolve(url, "list"))
    }

    @Test fun legacy_raw_key_mapping_resolves_and_hashes_with_the_raw_key() {
        val raw = "https://lh3.googleusercontent.com/legacy=s480?token=123"
        val rawKey = ArtworkKeys.sha256(raw)
        val canonicalKey = keyOf(raw)
        assertNotEquals(rawKey, canonicalKey)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(rawKey to CardDesign(cardKey = rawKey, listDesignId = "d")),
                designs = mapOf("d" to design("d", 9, accent = true)),
            ),
        )
        val rawHash = hashFor("d", 9, cardKey = rawKey, accent = true)
        putArtwork(rawHash)
        putArtwork(hashFor("d", 9, cardKey = canonicalKey, accent = true))
        assertEquals(fileUri(rawHash), ArtworkResponder(bridge).resolve(raw, "list"))
    }

    @Test fun disabled_card_wins_over_rules_and_auto_skin() {
        val url = "https://lh3.googleusercontent.com/disabled"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d", enabled = false)),
                designs = mapOf(
                    "d" to design("d", 1),
                    "night" to design("night", 2),
                    "builtin_gradient" to design("builtin_gradient", 3),
                ),
                autoSkinNewCards = true,
                rules = listOf(SkinRule(trigger = "daily_rotate", theme = "night", enabled = true, themes = listOf("night"))),
            ),
        )
        putArtwork(hashFor("d", 1))
        putArtwork(hashFor("night", 2))
        putArtwork(hashFor("builtin_gradient", 3))
        assertNull(ArtworkResponder(bridge).resolve(url, "list"))
    }

    @Test fun hidden_card_serves_privacy_artwork_only_when_it_exists() {
        val url = "https://lh3.googleusercontent.com/hidden"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d", hidden = true)),
                designs = mapOf("d" to design("d", 1)),
            ),
        )
        putArtwork(hashFor("d", 1))
        val responder = ArtworkResponder(bridge)
        assertNull(responder.resolve(url, "list"))
        putSpecial("__privacy.png")
        assertEquals(specialUri("__privacy.png"), responder.resolve(url, "list"))
    }

    @Test fun global_privacy_and_demo_override_every_mapping() {
        val url = "https://lh3.googleusercontent.com/global"
        val key = keyOf(url)
        val base = BridgeConfig(
            cards = mapOf(key to card(list = "d")),
            designs = mapOf("d" to design("d", 1)),
        )
        putArtwork(hashFor("d", 1))
        putSpecial("__privacy.png")
        putSpecial("__demo.png")
        val responder = ArtworkResponder(bridge)

        bridge.writeConfig(base.copy(globalMode = "privacy"))
        assertEquals(specialUri("__privacy.png"), responder.resolve(url, "list"))
        bridge.writeConfig(base.copy(globalMode = "demo"))
        assertEquals(specialUri("__demo.png"), responder.resolve(url, "tap"))
        bridge.writeConfig(base.copy(globalMode = "normal"))
        assertEquals(fileUri(hashFor("d", 1)), responder.resolve(url, "list"))
    }

    @Test fun auto_skin_new_cards_applies_to_user_sites_but_never_to_auto_or_observe() {
        val url = "https://example.com/unmapped.png"
        val fallback = design("builtin_gradient", 42)
        bridge.writeConfig(BridgeConfig(designs = mapOf("builtin_gradient" to fallback), autoSkinNewCards = true))
        putArtwork(hashFor("builtin_gradient", 42))
        val responder = ArtworkResponder(bridge)
        assertNull(responder.resolve(url, "auto"))
        assertNull(responder.resolve(url, "observe"))
        assertEquals(fileUri(hashFor("builtin_gradient", 42)), responder.resolve(url, "list"))
        assertEquals(fileUri(hashFor("builtin_gradient", 42)), responder.resolve(url, "manual"))

        bridge.writeConfig(BridgeConfig(designs = mapOf("builtin_gradient" to fallback), autoSkinNewCards = false))
        assertNull(responder.resolve(url, "list"))
    }

    @Test fun auto_site_rules_and_global_modes_only_touch_mapped_or_card_cdn_urls() {
        val iconUrl = "https://example.com/brand/banner"
        val pngIconUrl = "https://example.com/icon.png"
        val mappedUrl = "https://example.com/brand/card-banner"
        val cdnUrl = "https://lh3.googleusercontent.com/card-auto"
        val rule = SkinRule(trigger = "daily_rotate", theme = "", enabled = true, themes = listOf("night"))
        val base = BridgeConfig(
            cards = mapOf(keyOf(mappedUrl) to card(list = "d")),
            designs = mapOf(
                "d" to design("d", 1),
                "night" to design("night", 2),
                "builtin_gradient" to design("builtin_gradient", 3),
            ),
            rules = listOf(rule),
            autoSkinNewCards = true,
        )
        bridge.writeConfig(base)
        listOf(hashFor("d", 1), hashFor("night", 2), hashFor("builtin_gradient", 3)).forEach { putArtwork(it) }
        putSpecial("__privacy.png")
        putSpecial("__demo.png")
        val responder = ArtworkResponder(bridge)

        // Tracked URLs (card CDN, or already mapped) are reskinned by the rule at an auto site.
        assertEquals(fileUri(hashFor("night", 2)), responder.resolve(cdnUrl, "auto"))
        assertEquals(fileUri(hashFor("night", 2)), responder.resolve(mappedUrl, "auto"))
        // Other images the image loader sees are left alone even while the rule is active.
        assertNull(responder.resolve(iconUrl, "auto"))
        // A .png on a non-CDN host only looks like artwork by extension: icons match that, so the
        // auto site must not replace it with a rule, a global mode, or the auto-skin fallback.
        assertNull(responder.resolve(pngIconUrl, "auto"))

        bridge.writeConfig(base.copy(globalMode = "privacy"))
        assertEquals(specialUri("__privacy.png"), responder.resolve(cdnUrl, "auto"))
        assertNull(responder.resolve(iconUrl, "auto"))
        assertNull(responder.resolve(pngIconUrl, "auto"))
        // User-configured sites keep acting on every URL they are handed.
        assertEquals(specialUri("__privacy.png"), responder.resolve(iconUrl, "list"))
        assertEquals(specialUri("__privacy.png"), responder.resolve(pngIconUrl, "list"))
    }

    @Test fun rotation_follows_epoch_day_and_falls_back_to_the_slot_when_the_design_is_missing() {
        val url = "https://lh3.googleusercontent.com/rotate"
        val key = keyOf(url)
        val today = LocalDate.now().toEpochDay()
        val ids = listOf("a", "b")
        val picked = ids[(today % ids.size).toInt()]
        val pickedAt = if (picked == "a") 1L else 2L
        val base = BridgeConfig(
            cards = mapOf(key to card(list = "slot", rotate = ids)),
            designs = mapOf("a" to design("a", 1), "b" to design("b", 2), "slot" to design("slot", 3)),
        )
        bridge.writeConfig(base)
        putArtwork(hashFor("a", 1))
        putArtwork(hashFor("b", 2))
        putArtwork(hashFor("slot", 3))
        val responder = ArtworkResponder(bridge)
        assertEquals(fileUri(hashFor(picked, pickedAt)), responder.resolve(url, "list"))

        bridge.writeConfig(base.copy(cards = mapOf(key to card(list = "slot", rotate = listOf("ghost")))))
        assertEquals(fileUri(hashFor("slot", 3)), responder.resolve(url, "list"))
    }

    @Test fun matching_rule_beats_card_mapping_and_missing_rule_artwork_falls_through() {
        val url = "https://lh3.googleusercontent.com/rule"
        val key = keyOf(url)
        val today = LocalDate.now().toEpochDay()
        val themes = listOf("r1", "r2")
        val picked = themes[(today % themes.size).toInt()]
        val pickedAt = if (picked == "r1") 11L else 22L
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d")),
                designs = mapOf("d" to design("d", 1), "r1" to design("r1", 11), "r2" to design("r2", 22)),
                rules = listOf(SkinRule(trigger = "daily_rotate", theme = "", enabled = true, themes = themes)),
            ),
        )
        putArtwork(hashFor("d", 1))
        val responder = ArtworkResponder(bridge)
        // Rule matches but its artwork has not been generated yet: fall through to the card mapping.
        assertEquals(fileUri(hashFor("d", 1)), responder.resolve(url, "list"))
        putArtwork(hashFor("r1", 11))
        putArtwork(hashFor("r2", 22))
        assertEquals(fileUri(hashFor(picked, pickedAt)), responder.resolve(url, "list"))
    }

    @Test fun single_theme_rule_serves_its_chosen_custom_design() {
        val url = "https://lh3.googleusercontent.com/custom-rule"
        bridge.writeConfig(
            BridgeConfig(
                designs = mapOf("my_design" to design("my_design", 31)),
                rules = listOf(
                    SkinRule(
                        trigger = "schedule",
                        theme = "my_design",
                        enabled = true,
                        startMinute = 0,
                        endMinute = 24 * 60,
                        daysMask = 127,
                        windows = listOf("0-1440"),
                    ),
                ),
            ),
        )
        putArtwork(hashFor("my_design", 31))
        assertEquals(fileUri(hashFor("my_design", 31)), ArtworkResponder(bridge).resolve(url, "list"))
    }

    @Test fun higher_priority_rule_wins_when_several_rules_match() {
        val url = "https://lh3.googleusercontent.com/priority-rule"
        val first = SkinRule(trigger = "daily_rotate", theme = "", enabled = true, themes = listOf("higher"))
        val second = SkinRule(trigger = "daily_rotate", theme = "", enabled = true, themes = listOf("lower"))
        val base = BridgeConfig(
            designs = mapOf("higher" to design("higher", 41), "lower" to design("lower", 42)),
        )
        putArtwork(hashFor("higher", 41))
        putArtwork(hashFor("lower", 42))

        bridge.writeConfig(base.copy(rules = listOf(first, second)))
        assertEquals(fileUri(hashFor("higher", 41)), ArtworkResponder(bridge).resolve(url, "list"))

        bridge.writeConfig(base.copy(rules = listOf(second, first)))
        assertEquals(fileUri(hashFor("lower", 42)), ArtworkResponder(bridge).resolve(url, "list"))
    }

    @Test fun mapping_without_generated_artwork_passes_through() {
        val url = "https://lh3.googleusercontent.com/no-png"
        val key = keyOf(url)
        bridge.writeConfig(
            BridgeConfig(
                cards = mapOf(key to card(list = "d")),
                designs = mapOf("d" to design("d", 1)),
            ),
        )
        assertNull(ArtworkResponder(bridge).resolve(url, "list"))
    }

    @Test fun non_http_and_blank_urls_pass_through() {
        val responder = ArtworkResponder(bridge)
        assertNull(responder.resolve("", "list"))
        assertNull(responder.resolve("file:///tmp/a.png", "list"))
        assertNull(responder.resolve("ftp://example.com/a.png", "auto"))
    }

    @Test fun observe_records_artwork_like_and_mapped_urls_only() {
        val mapped = "https://example.com/brand/asset?id=1"
        val key = keyOf(mapped)
        bridge.writeConfig(BridgeConfig(cards = mapOf(key to card(list = "d")), designs = mapOf("d" to design("d", 1))))
        val responder = ArtworkResponder(bridge)
        responder.observe("https://example.com/analytics?ev=open")
        responder.observe("https://example.com/icon.png")
        responder.observe(mapped)
        responder.observe("file:///local/path")
        val seen = awaitSeen { it.size >= 2 }
        assertEquals(setOf("https://example.com/icon.png", mapped), seen.map { it.url }.toSet())
        assertTrue(seen.all { it.context == "observe" })
        assertEquals(keyOf(mapped), seen.first { it.url == mapped }.sha256)
    }

    private fun awaitSeen(predicate: (List<SeenEntry>) -> Boolean): List<SeenEntry> {
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline) {
            val seen = bridge.readSeen()
            if (predicate(seen)) return seen
            Thread.sleep(20)
        }
        return bridge.readSeen()
    }
}
