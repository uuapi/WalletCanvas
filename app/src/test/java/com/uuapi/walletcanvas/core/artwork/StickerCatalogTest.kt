package com.uuapi.walletcanvas.core.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerCatalogTest {
    @Test fun built_in_stickers_have_unique_ids_and_labels() {
        val all = StickerCatalog.all
        assertTrue(all.size >= 12)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.label }.toSet().size)
        all.forEach { sticker ->
            assertTrue(sticker.id.matches(Regex("[a-z]+")))
            assertTrue(sticker.label.isNotBlank())
            assertTrue(StickerCatalog.has(sticker.id))
            assertEquals(sticker.label, StickerCatalog.label(sticker.id))
        }
    }

    @Test fun unknown_or_blank_ids_are_not_built_in_and_echo_back() {
        assertFalse(StickerCatalog.has(""))
        assertFalse(StickerCatalog.has("not-a-sticker"))
        assertFalse(StickerCatalog.has("STAR"))
        assertEquals("not-a-sticker", StickerCatalog.label("not-a-sticker"))
        assertEquals("", StickerCatalog.label(""))
    }
}
