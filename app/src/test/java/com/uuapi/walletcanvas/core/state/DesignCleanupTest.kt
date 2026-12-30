package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.SkinRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignCleanupTest {
    @Test
    fun stripDesignFromCards_clears_slots_rotation_and_history_for_the_deleted_design() {
        val cards = mapOf(
            "card-a" to CardDesign(
                cardKey = "card-a",
                listDesignId = "gone",
                tapDesignId = "keep",
                rotateDesignIds = listOf("gone", "keep", "gone"),
                history = listOf("gone|gone", "gone|keep", "keep|gone", "other|gone", "|gone"),
            ),
            "card-b" to CardDesign(cardKey = "card-b", listDesignId = "keep", tapDesignId = "keep"),
        )

        val updated = stripDesignFromCards(cards, "gone")

        val a = updated.getValue("card-a")
        assertNull(a.listDesignId)
        assertEquals("keep", a.tapDesignId)
        assertEquals(listOf("keep"), a.rotateDesignIds)
        assertEquals(listOf("|keep", "keep|", "other|"), a.history)
        // Unrelated cards pass through untouched.
        assertEquals(cards.getValue("card-b"), updated.getValue("card-b"))
    }

    @Test
    fun stripDesignFromCards_keeps_cards_without_any_reference() {
        val cards = mapOf("card-a" to CardDesign(cardKey = "card-a", listDesignId = "keep"))
        assertEquals(cards, stripDesignFromCards(cards, "gone"))
    }

    @Test
    fun stripDesignFromRules_drops_rules_that_only_referenced_the_deleted_design() {
        val rules = listOf(
            SkinRule(trigger = "dark_mode", theme = "gone", enabled = true),
            SkinRule(trigger = "charging", theme = "keep", enabled = true),
            SkinRule(trigger = "low_battery", theme = "gone", enabled = true, themes = listOf("gone")),
            SkinRule(trigger = "schedule", theme = "", enabled = true, themes = listOf("other")),
        )

        val updated = stripDesignFromRules(rules, "gone")

        assertEquals(listOf("charging", "schedule"), updated.map { it.trigger })
        assertEquals("keep", updated.first().theme)
        assertTrue(updated.none { it.theme == "gone" || "gone" in it.themes })
    }

    @Test
    fun stripDesignFromRules_trims_daily_rotation_and_clears_its_unused_theme() {
        val rotate = SkinRule(
            trigger = "daily_rotate",
            theme = "gone",
            enabled = true,
            themes = listOf("gone", "keep", "other"),
        )
        val onlyGone = SkinRule(trigger = "daily_rotate", theme = "gone", enabled = true, themes = listOf("gone"))

        val updated = stripDesignFromRules(listOf(rotate, onlyGone), "gone")

        assertEquals(1, updated.size)
        val kept = updated.single()
        assertEquals("daily_rotate", kept.trigger)
        assertEquals("", kept.theme)
        assertEquals(listOf("keep", "other"), kept.themes)
        assertTrue(kept.enabled)
        assertFalse(updated.any { it.themes.contains("gone") })
    }

    @Test
    fun stripDesignFromRules_leaves_unrelated_rules_untouched() {
        val rules = listOf(
            SkinRule(trigger = "dark_mode", theme = "night", enabled = true),
            SkinRule(trigger = "schedule", theme = "day", enabled = false, startMinute = 480, endMinute = 1080),
        )
        assertEquals(rules, stripDesignFromRules(rules, "gone"))
    }
}