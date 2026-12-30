package com.uuapi.walletcanvas.ui

import com.uuapi.walletcanvas.core.discovery.ArtworkKeys
import com.uuapi.walletcanvas.core.model.BridgeConfig
import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.SeenEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class CardsMappingKeyTest {
    private val url = "https://example.com/card/a.png?w=400&token=abc"
    private val canonical = ArtworkKeys.sha256(ArtworkKeys.canonicalize(url))
    private val raw = ArtworkKeys.sha256(url)
    private val entry = SeenEntry(url = url, sha256 = canonical)

    private fun configWith(vararg keys: String) = BridgeConfig(
        cards = keys.associateWith { CardDesign(cardKey = it, listDesignId = "design-1") },
    )

    @Test
    fun canonical_mapping_wins_when_both_keys_exist() {
        assertEquals(canonical, resolveCardMappingKey(configWith(canonical, raw), entry))
    }

    @Test
    fun legacy_raw_key_mapping_is_found_when_canonical_is_absent() {
        assertEquals(raw, resolveCardMappingKey(configWith(raw), entry))
    }

    @Test
    fun unmapped_card_falls_back_to_the_canonical_key() {
        assertEquals(canonical, resolveCardMappingKey(configWith(), entry))
        assertEquals(canonical, resolveCardMappingKey(configWith("some-other-card"), entry))
    }
}