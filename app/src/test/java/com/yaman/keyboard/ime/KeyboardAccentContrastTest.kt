package com.yaman.keyboard.ime

import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardAccentContrastTest {
    @Test
    fun whiteKeyboardGlyphMeetsContrastAcrossBuiltInThemeAccents() {
        val accents = listOf(
            0xFF1E6FD9.toInt(), // ocean
            0xFF3F7DF0.toInt(), // midnight
            0xFFD62A43.toInt(), // ruby
            0xFFD6336C.toInt(), // rose
            0xFF16A060.toInt(), // emerald
            0xFF0F9D68.toInt(), // mint
            0xFF8B5CF6.toInt(), // violet
            0xFFE0650A.toInt(), // sunset
            0xFFB98500.toInt(), // gold
            0xFF0D9488.toInt(), // graphite
            0xFF7C93F0.toInt(), // default
        )

        accents.forEach { accent ->
            val readableFill = KeyboardAccentContrast.forWhiteGlyph(accent)
            assertTrue(
                "Theme accent 0x${accent.toUInt().toString(16)} should keep the white keyboard icon readable",
                KeyboardAccentContrast.contrastRatio(readableFill, 0xFFFFFFFF.toInt()) >= 4.5,
            )
        }
    }

    @Test
    fun alreadyReadableDarkAccentIsPreserved() {
        val accent = 0xFF006600.toInt()
        assertTrue(KeyboardAccentContrast.contrastRatio(accent, 0xFFFFFFFF.toInt()) >= 4.5)
        assertTrue(KeyboardAccentContrast.forWhiteGlyph(accent) == accent)
    }
}
