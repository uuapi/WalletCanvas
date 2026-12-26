package com.uuapi.walletcanvas.hook

import com.uuapi.walletcanvas.core.model.HookSignatureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoHookSitesTest {
    @Test fun descriptorToName_mapsObjectDescriptorsOnly() {
        assertEquals("pcm", DexClasses.descriptorToName("Lpcm;"))
        assertEquals("a.b.C", DexClasses.descriptorToName("La/b/C;"))
        assertNull(DexClasses.descriptorToName("[Lpcm;"))
        assertNull(DexClasses.descriptorToName("I"))
        assertNull(DexClasses.descriptorToName("L;"))
    }

    @Test fun key_and_sameSignature_ignore_nonIdentityFields() {
        val a = HookSignatureSpec("pcm", "i", listOf("java.lang.Object"), urlArgIndex = 0, replaceMode = "arg", context = "auto")
        val b = a.copy(urlArgIndex = 3, context = "list", enabled = false)
        assertTrue(AutoHookSites.sameSignature(a, b))
        assertEquals("pcm#i(java.lang.Object)", AutoHookSites.key(a))
        assertFalse(AutoHookSites.sameSignature(a, a.copy(parameterTypes = listOf("java.lang.String"))))
        assertFalse(AutoHookSites.sameSignature(a, a.copy(methodName = "g")))
    }

    @Test fun builtinCandidate_excludesPassiveObserver() {
        val probe = AutoHookSites.candidates().first { it.replaceMode == "observe" }
        assertFalse(AutoHookSites.isBuiltinCandidate(probe))
        val glide = AutoHookSites.candidates().first { it.replaceMode == "arg" }
        assertTrue(AutoHookSites.isBuiltinCandidate(glide))
        // Structurally probed sites share context "auto" but are not built-in candidates.
        val probed = HookSignatureSpec("pcm", "i", listOf("java.lang.Object"), context = "auto")
        assertFalse(AutoHookSites.isBuiltinCandidate(probed))
    }
}