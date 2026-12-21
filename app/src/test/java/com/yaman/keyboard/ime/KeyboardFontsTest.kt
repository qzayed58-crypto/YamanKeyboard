package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardFontsTest {

    @Test fun currentDefaultIsFirstInBothLists() {
        assertEquals(KeyboardFonts.DEFAULT_ID, KeyboardFonts.arabicOptions.first().id)
        assertEquals(KeyboardFonts.DEFAULT_ID, KeyboardFonts.latinOptions.first().id)
    }

    @Test fun unknownFontFallsBackToDefault() {
        assertEquals(KeyboardFonts.DEFAULT_ID, KeyboardFonts.normalizeArabic("missing"))
        assertEquals(KeyboardFonts.DEFAULT_ID, KeyboardFonts.normalizeLatin(null))
        assertEquals("naskh", KeyboardFonts.normalizeArabic("naskh"))
        assertEquals("monospace", KeyboardFonts.normalizeLatin("monospace"))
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
