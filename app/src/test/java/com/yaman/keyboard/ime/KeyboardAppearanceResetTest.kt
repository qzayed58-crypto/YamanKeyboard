package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardAppearanceResetTest {
    @Test
    fun resetClearsAppearanceOverridesAndWallpaperButPreservesOtherSettings() {
        val storedPreferences = mutableMapOf<String, Any>()
        KeyboardAppearancePreferences.resetPreferenceKeys.forEach { storedPreferences[it] = "custom" }
        storedPreferences["theme"] = "mint"
        storedPreferences["key_height"] = 61
        storedPreferences["toolbar_order"] = "set,quran,clip"
        storedPreferences["learn_words"] = false

        KeyboardAppearancePreferences.resetPreferences { key -> storedPreferences.remove(key) }

        KeyboardAppearancePreferences.colorKeys.forEach { key -> assertFalse("$key should be reset", key in storedPreferences) }
        assertFalse(KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH in storedPreferences)
        assertFalse(KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES in storedPreferences)
        assertEquals("mint", storedPreferences["theme"])
        assertEquals(61, storedPreferences["key_height"])
        assertEquals("set,quran,clip", storedPreferences["toolbar_order"])
        assertEquals(false, storedPreferences["learn_words"])
        assertEquals(
            KeyboardAppearancePreferences.colorKeys + setOf(
                KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH,
                KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES,
            ),
            KeyboardAppearancePreferences.resetPreferenceKeys,
        )
    }

    @Test
    fun removingOverridesRestoresThemeResolvedDefaults() {
        val theme = KeyboardColors(
            background = 0xFF112233.toInt(),
            key = 0xFF445566.toInt(),
            special = 0xFF778899.toInt(),
            text = 0xFFAABBCC.toInt(),
            accent = 0xFFDDEEFF.toInt(),
        )

        val defaults = KeyboardAppearanceColors.resolve(theme, KeyboardPreferences())

        assertEquals(theme.text, defaults.suggestionText)
        assertEquals(theme.background, defaults.suggestionBackground)
        assertEquals(theme.text, defaults.toolGlyph)
        assertEquals(theme.background, defaults.toolbarBackground)
        assertEquals(theme.key, defaults.numberKeyBackground)
        assertEquals(theme.text, defaults.numberKeyGlyph)
        assertEquals(theme.key, defaults.letterSymbolKeyBackground)
        assertEquals(theme.special, defaults.bottomButtonBackground)
        assertTrue(KeyboardPreferences().keyboardBackgroundImagePath.isEmpty())
    }
}
