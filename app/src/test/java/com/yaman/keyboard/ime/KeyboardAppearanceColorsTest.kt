package com.yaman.keyboard.ime

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardAppearanceColorsTest {
    private val theme = KeyboardColors(
        background = 0xFF0A141E.toInt(),
        key = 0xFF28323C.toInt(),
        special = 0xFF46505A.toInt(),
        text = 0xFF646E78.toInt(),
        accent = 0xFF828C96.toInt(),
    )

    @Test
    fun defaultsRetainThemeColorsForEveryIndependentRole() {
        val appearance = KeyboardAppearanceColors.resolve(theme, KeyboardPreferences())

        assertEquals(theme.text, appearance.suggestionText)
        assertEquals(theme.background, appearance.suggestionBackground)
        assertEquals(theme.text, appearance.toolGlyph)
        assertEquals(theme.background, appearance.toolbarBackground)
        assertEquals(theme.key, appearance.numberKeyBackground)
        assertEquals(theme.text, appearance.letterSymbolGlyph)
        assertEquals(theme.key, appearance.letterSymbolKeyBackground)
        assertEquals(theme.special, appearance.bottomButtonBackground)
        assertEquals(theme.text, appearance.bottomButtonGlyph)
    }

    @Test
    fun selectedColorsStayIndependentAcrossRowsAndGlyphRoles() {
        val numberBackground = 0xFFFF0000.toInt()
        val letterBackground = 0xFF00FF00.toInt()
        val bottomBackground = 0xFF0000FF.toInt()
        val letterGlyph = 0xFFFFFF00.toInt()
        val bottomGlyph = 0xFFFF00FF.toInt()
        val appearance = KeyboardAppearanceColors.resolve(
            theme,
            KeyboardPreferences(
                numberKeyBackgroundColor = numberBackground,
                letterSymbolKeyBackgroundColor = letterBackground,
                bottomButtonBackgroundColor = bottomBackground,
                letterSymbolGlyphColor = letterGlyph,
                bottomButtonGlyphColor = bottomGlyph,
            ),
        )

        assertEquals(numberBackground, appearance.keyBackground(rowIndex = 0, lastRowIndex = 3))
        assertEquals(letterBackground, appearance.keyBackground(rowIndex = 1, lastRowIndex = 3))
        assertEquals(bottomBackground, appearance.keyBackground(rowIndex = 3, lastRowIndex = 3))
        assertEquals(theme.text, appearance.keyGlyph(rowIndex = 0, lastRowIndex = 3, themeTextColor = theme.text))
        assertEquals(letterGlyph, appearance.keyGlyph(rowIndex = 1, lastRowIndex = 3, themeTextColor = theme.text))
        assertEquals(bottomGlyph, appearance.keyGlyph(rowIndex = 3, lastRowIndex = 3, themeTextColor = theme.text))
    }

    @Test
    fun transparentBackgroundsRemainTransparentOverWallpaper() {
        assertEquals(Color.TRANSPARENT, KeyboardAppearancePreferences.overImage(Color.TRANSPARENT, 138))
        assertEquals(Color.TRANSPARENT, KeyboardAppearancePreferences.overImage(0xFFFF0000.toInt(), 0))
        assertEquals(0x60A1B2C3, KeyboardAppearancePreferences.overImage(0xC0A1B2C3.toInt(), 128))
    }

    @Test
    fun storedColorsKeepTheirAlpha() {
        assertEquals("#80010203", KeyboardAppearancePreferences.encodeColor(0x80010203.toInt()))
    }
}
