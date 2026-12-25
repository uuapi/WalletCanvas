package com.uuapi.walletcanvas.core.discovery

import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import com.uuapi.walletcanvas.hook.AutoHookSites
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun canonicalize_dropsVolatileTokensAndKeepsSizeParams() {
        assertEquals(
            "https://example.com/card/a.png?h=200&w=400",
            ArtworkKeys.canonicalize("https://example.com/card/a.png?w=400&token=abc&h=200&sig=xyz"),
        )
    }

    @Test
    fun canonicalize_returnsBaseUrlWhenNoSizeParams() {
        assertEquals(
            "https://example.com/card/a.png",
            ArtworkKeys.canonicalize("https://example.com/card/a.png?token=1&expires=2"),
        )
    }

    @Test
    fun canonicalize_stripsFragmentAndHandlesPlainUrls() {
        assertEquals(
            "https://example.com/card/a.png",
            ArtworkKeys.canonicalize("https://example.com/card/a.png#frag"),
        )
        assertEquals(
            "https://example.com/card/a.png",
            ArtworkKeys.canonicalize("https://example.com/card/a.png"),
        )
    }

    @Test
    fun canonicalize_stripsGoogleImageSizeOptionsFromPath() {
        val bare = "https://lh3.googleusercontent.com/mIdBXrMRjO3oFRBORQBUcNNowVJWyH21ZwL0up9n0kIcfwMpUh9oGM7p"
        assertEquals(bare, ArtworkKeys.canonicalize("$bare=w576"))
        assertEquals(bare, ArtworkKeys.canonicalize("$bare=s480-c"))
        assertEquals(bare, ArtworkKeys.canonicalize("$bare=w576-h300-p-k-no-nu"))
        // Non-Google hosts keep a path-level "=" untouched.
        assertEquals(
            "https://example.com/card/a.png=contains=equals",
            ArtworkKeys.canonicalize("https://example.com/card/a.png=contains=equals"),
        )
        assertEquals(ArtworkKeys.sha256(bare), ArtworkKeys.sha256(ArtworkKeys.canonicalize("$bare=w576")))
    }

    @Test
    fun rotatedSignedTokensMapToSameCanonicalCardKey() {
        val first = "https://example.com/card/a.png?w=400&token=old&sig=1"
        val second = "https://example.com/card/a.png?w=400&token=new&sig=2"
        assertNotEquals(ArtworkKeys.sha256(first), ArtworkKeys.sha256(second))
        assertEquals(
            ArtworkKeys.sha256(ArtworkKeys.canonicalize(first)),
            ArtworkKeys.sha256(ArtworkKeys.canonicalize(second)),
        )
    }

    @Test
    fun artworkHash_isStableWithoutAccentAndVariesPerCardWithAccent() {
        val plainA = ArtworkKeys.artworkHash("builtin_gradient", 100L, "cardA", accentFromCard = false)
        val plainB = ArtworkKeys.artworkHash("builtin_gradient", 100L, "cardB", accentFromCard = false)
        assertEquals(plainA, plainB)

        val accentA = ArtworkKeys.artworkHash("builtin_gradient", 100L, "cardA", accentFromCard = true)
        val accentB = ArtworkKeys.artworkHash("builtin_gradient", 100L, "cardB", accentFromCard = true)
        assertNotEquals(accentA, accentB)
        assertNotEquals(plainA, accentA)
    }

    @Test
    fun artworkHash_changesWhenDesignIsUpdated() {
        val first = ArtworkKeys.artworkHash("custom_1", 100L)
        val second = ArtworkKeys.artworkHash("custom_1", 200L)
        assertNotEquals(first, second)
    }

    @Test
    fun autoHookSites_areDeduplicatedBySignature() {
        val manual = HookSignatureSpec(
            className = "com.bumptech.glide.RequestBuilder",
            methodName = "load",
            parameterTypes = listOf("java.lang.String"),
        )
        val candidates = AutoHookSites.candidates()
        assertTrue(candidates.any { AutoHookSites.sameSignature(it, manual) })
        assertFalse(candidates.any { it.className.isEmpty() || it.methodName.isEmpty() })
    }

    @Test
    fun likelyArtworkUrl_acceptsImageFilesAndGoogleImageCdn() {
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://example.com/card/a.PNG?token=1"))
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://cdn.example.com/a/b.webp#frag"))
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://lh3.googleusercontent.com/abc123"))
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://play-lh.googleusercontent.com/xyz=w400-h300"))
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://lh3.ggpht.com/abc"))
        assertTrue(ArtworkKeys.isLikelyArtworkUrl("https://googleusercontent.com/abc"))
    }

    @Test
    fun likelyArtworkUrl_rejectsIconsPagesAndLocalFiles() {
        assertFalse(ArtworkKeys.isLikelyArtworkUrl("https://www.google.com/"))
        assertFalse(ArtworkKeys.isLikelyArtworkUrl("https://example.com/api/v1/cards?format=png"))
        assertFalse(ArtworkKeys.isLikelyArtworkUrl("https://notgoogleusercontent.com/abc"))
        assertFalse(ArtworkKeys.isLikelyArtworkUrl("file:///data/local/tmp/a.png"))
        assertFalse(ArtworkKeys.isLikelyArtworkUrl("not a url"))
        assertFalse(ArtworkKeys.isLikelyArtworkUrl(""))
    }

    @Test
    fun autoHookOffersOnlyPassiveObserveSiteWithObserveContext() {
        val passive = AutoHookSites.candidates().filter { it.replaceMode == "observe" }
        assertTrue(passive.isNotEmpty())
        assertTrue(passive.all { it.context == "observe" })
        assertTrue(AutoHookSites.candidates().filter { it.replaceMode == "arg" }.all { it.context == "auto" })
    }
}
