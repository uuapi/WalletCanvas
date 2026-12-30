package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SkinRule
import org.junit.Assert.assertEquals
import org.junit.Test

class RulePlanTest {
    private fun rule(
        trigger: String,
        enabled: Boolean = true,
        theme: String = "builtin_carbon",
        themes: List<String> = emptyList(),
    ) = SkinRule(trigger = trigger, theme = theme, enabled = enabled, themes = themes)

    private fun design(id: String) = DesignSpec(id = id, name = "设计 $id")

    @Test fun upsert_rule_replaces_in_place_and_appends_new_triggers() {
        val rules = listOf(rule("dark_mode"), rule("charging"), rule("low_battery"))
        val updated = rule("charging", enabled = false, theme = "custom")
        val afterUpdate = upsertRule(rules, updated)
        assertEquals(listOf("dark_mode", "charging", "low_battery"), afterUpdate.map { it.trigger })
        assertEquals(updated, afterUpdate[1])

        val appended = rule("daily_rotate", theme = "", themes = listOf("builtin_carbon"))
        val afterAppend = upsertRule(afterUpdate, appended)
        assertEquals(listOf("dark_mode", "charging", "low_battery", "daily_rotate"), afterAppend.map { it.trigger })
        assertEquals(appended, afterAppend.last())
    }

    @Test fun shift_rule_moves_one_step_and_ignores_edges() {
        val rules = listOf(rule("dark_mode"), rule("schedule"), rule("charging"))
        assertEquals(
            listOf("schedule", "dark_mode", "charging"),
            shiftRule(rules, "schedule", -1).map { it.trigger },
        )
        assertEquals(
            listOf("dark_mode", "charging", "schedule"),
            shiftRule(rules, "schedule", 1).map { it.trigger },
        )
        assertEquals(rules, shiftRule(rules, "dark_mode", -1))
        assertEquals(rules, shiftRule(rules, "charging", 1))
        assertEquals(rules, shiftRule(rules, "missing", -1))
    }

    @Test fun theme_choice_keeps_saved_design_and_falls_back_to_default() {
        val designs = mapOf("custom" to design("custom"), "builtin_carbon" to design("builtin_carbon"))
        assertEquals("custom", resolveRuleThemeChoice(rule("charging", theme = "custom"), designs, "builtin_carbon"))
        assertEquals("builtin_carbon", resolveRuleThemeChoice(rule("charging", theme = "deleted"), designs, "builtin_carbon"))
        assertEquals("builtin_carbon", resolveRuleThemeChoice(null, designs, "builtin_carbon"))
        assertEquals("builtin_carbon", resolveRuleThemeChoice(rule("dark_mode", theme = " "), designs, "builtin_carbon"))
    }

    @Test fun rule_labels_cover_every_trigger() {
        assertEquals("深色自动换肤", ruleLabel("dark_mode"))
        assertEquals("定时换肤", ruleLabel("schedule"))
        assertEquals("周末定时换肤", ruleLabel("schedule_weekend"))
        assertEquals("每日轮换", ruleLabel("daily_rotate"))
        assertEquals("充电中换肤", ruleLabel("charging"))
        assertEquals("低电量换肤", ruleLabel("low_battery"))
        assertEquals("unknown", ruleLabel("unknown"))
    }
}
