package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.CardDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchApplyTest {
    @Test
    fun batchCardKeys_trims_filters_blanks_and_dedupes_in_order() {
        val keys = batchCardKeys(listOf(" b ", "a", "", "  ", "a", "b", "c"))
        assertEquals(listOf("b", "a", "c"), keys)
    }

    @Test
    fun mergeBatchCards_applies_new_cards_and_leaves_others_untouched() {
        val untouched = CardDesign(cardKey = "keep", listDesignId = "old", tapDesignId = "old2", revision = 3)
        val cards = mapOf("keep" to untouched)

        val merged = mergeBatchCards(cards, listOf("new-a", "new-b"), "design", slot = "list")

        assertEquals(listOf("keep", "new-a", "new-b"), merged.keys.toList())
        assertEquals(untouched, merged.getValue("keep"))
        val a = merged.getValue("new-a")
        assertEquals("new-a", a.cardKey)
        assertEquals("design", a.listDesignId)
        assertNull(a.tapDesignId)
        assertEquals(1L, a.revision)
        assertTrue(a.enabled)
        assertTrue(a.history.isEmpty())
        assertEquals(a.copy(cardKey = "new-b"), merged.getValue("new-b"))
    }

    @Test
    fun mergeBatchCards_pushes_previous_slots_to_history_and_preserves_card_fields() {
        val history = listOf("h1|h1", "h2|h2", "h3|h3", "h4|h4", "h5|h5")
        val existing = CardDesign(
            cardKey = "card-a",
            listDesignId = "old-list",
            tapDesignId = null,
            revision = 4,
            tag = "主力",
            history = history,
            hidden = true,
            rotateDesignIds = listOf("r1", "r2"),
        )

        val merged = mergeBatchCards(mapOf("card-a" to existing), listOf("card-a"), "design", slot = "list")

        val a = merged.getValue("card-a")
        assertEquals("design", a.listDesignId)
        assertNull(a.tapDesignId)
        assertEquals(5L, a.revision)
        assertEquals("主力", a.tag)
        assertTrue(a.hidden)
        assertEquals(listOf("r1", "r2"), a.rotateDesignIds)
        // Oldest history entry falls off; the previous slot pair is appended.
        assertEquals(listOf("h2|h2", "h3|h3", "h4|h4", "h5|h5", "old-list|"), a.history)
    }

    @Test
    fun mergeBatchCards_respects_slot_variants() {
        val cards = mapOf(
            "card-a" to CardDesign(cardKey = "card-a", listDesignId = "old-list", tapDesignId = "old-tap"),
        )

        val tap = mergeBatchCards(cards, listOf("card-a"), "design", slot = "tap").getValue("card-a")
        assertEquals("old-list", tap.listDesignId)
        assertEquals("design", tap.tapDesignId)
        assertEquals(listOf("old-list|old-tap"), tap.history)

        val both = mergeBatchCards(cards, listOf("card-a"), "design", slot = "both").getValue("card-a")
        assertEquals("design", both.listDesignId)
        assertEquals("design", both.tapDesignId)
    }

    @Test
    fun mergeBatchCards_ignores_blank_and_duplicate_keys() {
        val cards = mapOf("card-a" to CardDesign(cardKey = "card-a", listDesignId = "first", revision = 2))

        val merged = mergeBatchCards(cards, listOf(" card-a ", "", "   ", "card-a"), "second", slot = "list")

        assertEquals(setOf("card-a"), merged.keys)
        val a = merged.getValue("card-a")
        // Only one pass: revision grows once and history has a single entry.
        assertEquals(3L, a.revision)
        assertEquals("second", a.listDesignId)
        assertEquals(listOf("first|"), a.history)
    }

    @Test
    fun mergeBatchCards_with_no_keys_returns_cards_unchanged() {
        val cards = mapOf("card-a" to CardDesign(cardKey = "card-a", listDesignId = "keep", revision = 1))
        assertEquals(cards, mergeBatchCards(cards, listOf("", "  "), "design", slot = "list"))
    }
}
