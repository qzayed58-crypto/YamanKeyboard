package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardFontsTest {

    @Test fun knownBoldFontsAreFirstInBothLists() {
        assertEquals("naskh", KeyboardFonts.arabicOptions.first().id)
        assertEquals("noto-sans", KeyboardFonts.latinOptions.first().id)
        assertEquals(listOf("naskh", "kufi", "amiri", "ruqaa", "noto-arabic"), KeyboardFonts.arabicOptions.map { it.id })
        assertEquals(listOf("noto-sans", "noto-serif", "lato"), KeyboardFonts.latinOptions.map { it.id })
        assertTrue(KeyboardFonts.arabicOptions.all { it.assetPath != null })
        assertTrue(KeyboardFonts.latinOptions.all { it.assetPath != null })
    }

    @Test fun unknownFontFallsBackToDefault() {
        assertEquals("naskh", KeyboardFonts.normalizeArabic("missing"))
        assertEquals("noto-sans", KeyboardFonts.normalizeLatin(null))
        assertEquals("kufi", KeyboardFonts.normalizeArabic("kufi"))
        assertEquals("naskh", KeyboardFonts.normalizeArabic("light"))
        assertEquals("lato", KeyboardFonts.normalizeLatin("lato"))
        assertEquals("noto-sans", KeyboardFonts.normalizeLatin("monospace"))
    }

    @Test fun latinFontCoversTurkishAndLatinLayoutsOnly() {
        assertTrue(KeyboardFonts.isLatinLayout("tr"))
        assertTrue(KeyboardFonts.isLatinLayout("en"))
        assertTrue(KeyboardFonts.isLatinLayout("es"))
        assertFalse(KeyboardFonts.isLatinLayout("ar"))
        assertTrue(KeyboardFonts.isArabicLayout("ar"))
        assertTrue(KeyboardFonts.isArabicLayout("harakat"))
    }
}
