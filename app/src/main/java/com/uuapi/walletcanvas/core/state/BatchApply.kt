package com.uuapi.walletcanvas.core.state

import com.uuapi.walletcanvas.core.model.CardDesign

/** Trims, drops blanks and removes duplicates while keeping the first-seen order. */
internal fun batchCardKeys(keys: List<String>): List<String> =
    keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/**
 * Card mappings after applying [designId] to every key in [cardKeys] in one pass. Mirrors a
 * single apply(): the previous slot pair is pushed onto history (max 5), the slots selected by
 * [slot] ("list" / "tap" / "both") point at [designId], tags, hidden flags and rotation lists are
 * preserved and each touched card's revision increases by one. Cards not in [cardKeys] pass
 * through untouched; blank keys are ignored and repeated keys are only applied once.
 */
internal fun mergeBatchCards(
    cards: Map<String, CardDesign>,
    cardKeys: List<String>,
    designId: String,
    slot: String,
): Map<String, CardDesign> {
    val merged = LinkedHashMap(cards)
    batchCardKeys(cardKeys).forEach { key ->
        val previous = merged[key]
        val previousSlot = encodeCardSlots(previous?.listDesignId, previous?.tapDesignId)
        val history = if (previousSlot != null) {
            (previous?.history.orEmpty() + previousSlot).takeLast(5)
        } else {
            previous?.history.orEmpty()
        }
        merged[key] = CardDesign(
            cardKey = key,
            listDesignId = if (slot == "list" || slot == "both") designId else previous?.listDesignId,
            tapDesignId = if (slot == "tap" || slot == "both") designId else previous?.tapDesignId,
            enabled = true,
            revision = (previous?.revision ?: 0L) + 1,
            tag = previous?.tag.orEmpty(),
            history = history,
            hidden = previous?.hidden ?: false,
            rotateDesignIds = previous?.rotateDesignIds.orEmpty(),
        )
    }
    return merged
}

/** Same "listId|tapId" encoding as [CardDesign.history]; null when neither slot is set. */
private fun encodeCardSlots(listId: String?, tapId: String?): String? {
    if (listId == null && tapId == null) return null
    return "${listId.orEmpty()}|${tapId.orEmpty()}"
}
