package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.CardDesign
import com.uuapi.walletcanvas.core.model.SkinRule

/**
 * Card mappings with every reference to [designId] removed: list / tap slots, rotation lists and
 * history entries. History entries that still reference another design keep their other slot.
 */
internal fun stripDesignFromCards(cards: Map<String, CardDesign>, designId: String): Map<String, CardDesign> =
    cards.mapValues { (_, card) ->
        card.copy(
            listDesignId = card.listDesignId?.takeIf { it != designId },
            tapDesignId = card.tapDesignId?.takeIf { it != designId },
            rotateDesignIds = card.rotateDesignIds.filter { it != designId },
            history = card.history.mapNotNull { entry ->
                val parts = entry.split('|', limit = 2)
                val list = parts.getOrNull(0)?.takeIf { it.isNotBlank() && it != designId }.orEmpty()
                val tap = parts.getOrNull(1)?.takeIf { it.isNotBlank() && it != designId }.orEmpty()
                if (list.isEmpty() && tap.isEmpty()) null else "$list|$tap"
            },
        )
    }

/**
 * Rules with [designId] removed. A rule's [SkinRule.theme] is cleared for daily rotation (which
 * uses [SkinRule.themes]) and when it points at the deleted design; a rule left with no theme at
 * all is dropped so it cannot stay enabled while doing nothing.
 */
internal fun stripDesignFromRules(rules: List<SkinRule>, designId: String): List<SkinRule> =
    rules.mapNotNull { rule ->
        val theme = if (rule.trigger == "daily_rotate") {
            ""
        } else {
            rule.theme.takeIf { it != designId && it.isNotBlank() }.orEmpty()
        }
        val themes = rule.themes.filter { it != designId }
        if (theme.isEmpty() && themes.isEmpty()) null else rule.copy(theme = theme, themes = themes)
    }