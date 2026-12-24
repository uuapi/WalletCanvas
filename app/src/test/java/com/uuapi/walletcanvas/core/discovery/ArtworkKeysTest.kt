package com.uuapi.walletcanvas.core.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ArtworkKeysTest {
    @Test
    fun sha256_matchesKnownVector() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ArtworkKeys.sha256(""),
        )
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            ArtworkKeys.sha256("hello"),
        )
    }

    @Test
    fun sha256_distinguishesCardUrls() {
        val a = ArtworkKeys.sha256("https://example.com/card/a.png?token=1")
        val b = ArtworkKeys.sha256("https://example.com/card/b.png?token=1")
        assertEquals(64, a.length)
        assertEquals(a, a.lowercase())
        assertNotEquals(a, b)
    }
}
