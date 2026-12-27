package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardFontsTest {

    @Test fun knownBoldFontsAreFirstInBothLists() {
        assertEquals("naskh", KeyboardFonts.arabicOptions.first().id)
        assertEquals("noto-sans", KeyboardFonts.latinOptions.first().id)
        assertEquals(
            listOf(
                "naskh", "kufi", "amiri", "ruqaa", "noto-arabic", "cairo", "tajawal",
                "almarai", "changa", "el-messiri", "ibm-plex-arabic",
                "baloo", "marhey", "lalezar",
            ),
            KeyboardFonts.arabicOptions.map { it.id },
        )
        assertEquals(
            listOf(
                "noto-sans", "noto-serif", "lato", "roboto", "open-sans", "inter",
                "montserrat", "poppins", "roboto-slab", "merriweather", "playfair", "oswald",
            ),
            KeyboardFonts.latinOptions.map { it.id },
        )
        // لا تقل العربية ولا الإنجليزية عن عشرة خطوط معروفة عريضة.
        assertTrue(KeyboardFonts.arabicOptions.size >= 10)
        assertTrue(KeyboardFonts.latinOptions.size >= 10)
        assertTrue(KeyboardFonts.arabicOptions.all { it.assetPath != null })
        assertTrue(KeyboardFonts.latinOptions.all { it.assetPath != null })
    }

    @Test fun unknownFontFallsBackToDefault() {
        assertEquals("baloo", KeyboardFonts.normalizeArabic("missing"))
        assertEquals("roboto-slab", KeyboardFonts.normalizeLatin(null))
        assertEquals("kufi", KeyboardFonts.normalizeArabic("kufi"))
        assertEquals("baloo", KeyboardFonts.normalizeArabic("light"))
        assertEquals("lato", KeyboardFonts.normalizeLatin("lato"))
        assertEquals("cairo", KeyboardFonts.normalizeArabic("cairo"))
        assertEquals("inter", KeyboardFonts.normalizeLatin("inter"))
        assertEquals("roboto-slab", KeyboardFonts.normalizeLatin("monospace"))
    }

    @Test fun numberNineFontsFollowCurrentLanguage() {
        // خلل مبلغ: في الإنجليزية ظهرت العربية لأن القائمة لم تُحدّث.
        assertEquals(14, KeyboardFonts.optionsForLanguage("ar").size)
        assertEquals(
            KeyboardFonts.arabicOptions.map { it.id },
            KeyboardFonts.optionsForLanguage("ar").map { it.id },
        )
        assertEquals(12, KeyboardFonts.optionsForLanguage("en").size)
        assertEquals(
            KeyboardFonts.latinOptions.map { it.id },
            KeyboardFonts.optionsForLanguage("en").map { it.id },
        )
        assertEquals(
            KeyboardFonts.latinOptions.map { it.id },
            KeyboardFonts.optionsForLanguage("tr").map { it.id },
        )
        assertEquals(
            KeyboardFonts.ARABIC_PREFERENCE_KEY,
            KeyboardFonts.preferenceKeyForLanguage("ar"),
        )
        assertEquals(
            KeyboardFonts.LATIN_PREFERENCE_KEY,
            KeyboardFonts.preferenceKeyForLanguage("en"),
        )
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
