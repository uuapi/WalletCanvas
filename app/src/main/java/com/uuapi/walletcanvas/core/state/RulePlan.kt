package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.SkinRule

/** Display name of a scenario rule trigger (settings page, messages and timeline events). */
internal fun ruleLabel(trigger: String): String = when (trigger) {
    "dark_mode" -> "深色自动换肤"
    "schedule" -> "定时换肤"
    "schedule_weekend" -> "周末定时换肤"
    "daily_rotate" -> "每日轮换"
    "charging" -> "充电中换肤"
    "low_battery" -> "低电量换肤"
    else -> trigger
}

/**
 * Replaces the rule with the same trigger where it already sits (keeping its priority), or
 * appends it at the end. Toggling a rule must not silently move it to the lowest priority.
 */
internal fun upsertRule(rules: List<SkinRule>, rule: SkinRule): List<SkinRule> {
    val index = rules.indexOfFirst { it.trigger == rule.trigger }
    if (index < 0) return rules + rule
    return rules.toMutableList().also { it[index] = rule }
}

/**
 * Moves the rule with [trigger] one step up ([delta] = -1) or down (+1). Returns the same list
 * when the rule is missing or already at the end it is moving towards.
 */
internal fun shiftRule(rules: List<SkinRule>, trigger: String, delta: Int): List<SkinRule> {
    val index = rules.indexOfFirst { it.trigger == trigger }
    if (index < 0) return rules
    val target = (index + delta).coerceIn(0, rules.lastIndex)
    if (target == index) return rules
    val next = rules.toMutableList()
    val moved = next.removeAt(index)
    next.add(target, moved)
    return next
}

/**
 * Theme a single-theme rule should keep: the existing choice while it still points at a saved
 * design, otherwise [defaultId] (the built-in design the rule ships with).
 */
internal fun resolveRuleThemeChoice(
    rule: SkinRule?,
    designs: Map<String, DesignSpec>,
    defaultId: String,
): String {
    val current = rule?.theme
    return if (current != null && current.isNotBlank() && designs.containsKey(current)) current else defaultId
}
