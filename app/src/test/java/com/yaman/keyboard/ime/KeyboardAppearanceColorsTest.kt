package com.yaman.keyboard.ime

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals(theme.text, appearance.numberKeyGlyph)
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
        assertEquals(theme.text, appearance.keyGlyph(rowIndex = 0, lastRowIndex = 3))
        assertEquals(letterGlyph, appearance.keyGlyph(rowIndex = 1, lastRowIndex = 3))
        assertEquals(bottomGlyph, appearance.keyGlyph(rowIndex = 3, lastRowIndex = 3))
    }

    @Test
    fun backgroundColorOverridesSurfaceBackgroundsOnlyWhenAllSurfacesIsEnabled() {
        val background = 0xFF14B8A6.toInt()
        val localOnly = KeyboardAppearanceColors.resolve(
            theme,
            KeyboardPreferences(keyboardBackgroundColor = background),
        )
        assertEquals(theme.background, localOnly.suggestionBackground)
        assertEquals(theme.background, localOnly.toolbarBackground)
        assertEquals(theme.key, localOnly.numberKeyBackground)
        assertEquals(theme.key, localOnly.letterSymbolKeyBackground)
        assertEquals(theme.special, localOnly.bottomButtonBackground)

        val allSurfaces = KeyboardAppearanceColors.resolve(
            theme,
            KeyboardPreferences(
                keyboardBackgroundColor = background,
                keyboardBackgroundImageAllSurfaces = true,
                suggestionTextColor = Color.YELLOW,
                toolGlyphColor = Color.CYAN,
                numberKeyGlyphColor = Color.RED,
                letterSymbolGlyphColor = Color.GREEN,
                bottomButtonGlyphColor = Color.BLUE,
            ),
        )
        assertEquals(background, allSurfaces.suggestionBackground)
        assertEquals(background, allSurfaces.toolbarBackground)
        assertEquals(background, allSurfaces.numberKeyBackground)
        assertEquals(background, allSurfaces.letterSymbolKeyBackground)
        assertEquals(background, allSurfaces.bottomButtonBackground)
        assertEquals(Color.YELLOW, allSurfaces.suggestionText)
        assertEquals(Color.CYAN, allSurfaces.toolGlyph)
        assertEquals(Color.RED, allSurfaces.numberKeyGlyph)
        assertEquals(Color.GREEN, allSurfaces.letterSymbolGlyph)
        assertEquals(Color.BLUE, allSurfaces.bottomButtonGlyph)
    }

    @Test
    fun backgroundPaletteHasFiftyDistinctOpaqueColors() {
        val palette = KeyboardAppearancePreferences.keyboardBackgroundPalette
        assertEquals(50, palette.size)
        assertEquals(50, palette.distinct().size)
        assertTrue(palette.all { it ushr 24 == 0xFF })
    }

    @Test
    fun transparentBackgroundsRemainTransparentOverWallpaper() {
        assertEquals(Color.TRANSPARENT, KeyboardAppearancePreferences.overImage(Color.TRANSPARENT, 138))
        assertEquals(Color.TRANSPARENT, KeyboardAppearancePreferences.overImage(0xFFFF0000.toInt(), 0))
        assertEquals(0x60A1B2C3, KeyboardAppearancePreferences.overImage(0xC0A1B2C3.toInt(), 128))
    }

    @Test
    fun numberGlyphsAndSymbolControlsUseTheirOwnColorGroups() {
        val numberBackground = 0xFFFF0000.toInt()
        val numberGlyph = 0xFFFFFF00.toInt()
        val bottomBackground = 0xFF0000FF.toInt()
        val bottomGlyph = 0xFFFF00FF.toInt()
        val appearance = KeyboardAppearanceColors.resolve(
            theme,
            KeyboardPreferences(
                numberKeyBackgroundColor = numberBackground,
                numberKeyGlyphColor = numberGlyph,
                bottomButtonBackgroundColor = bottomBackground,
                bottomButtonGlyphColor = bottomGlyph,
            ),
        )

        val arabicDigit = Key("٤", KeyAction.Text("٤"))
        assertEquals(numberBackground, appearance.keyBackground(rowIndex = 1, lastRowIndex = 4, key = arabicDigit))
        assertEquals(numberGlyph, appearance.keyGlyph(rowIndex = 1, lastRowIndex = 4, key = arabicDigit))

        listOf(KeyAction.ToggleSymbolPage, KeyAction.ToggleSymbolShift, KeyAction.Backspace).forEach { action ->
            val key = Key("symbol", action, special = true)
            assertEquals(bottomBackground, appearance.keyBackground(rowIndex = 3, lastRowIndex = 4, key = key))
            assertEquals(bottomGlyph, appearance.keyGlyph(rowIndex = 3, lastRowIndex = 4, key = key))
        }
    }

    @Test
    fun activeSymbolShiftStillUsesBottomButtonColors() {
        assertEquals(
            true,
            KeyboardAppearanceColors.resolve(theme, KeyboardPreferences())
                .keyUsesBottomColors(KeyAction.ToggleSymbolShift),
        )
    }

    @Test
    fun storedColorsKeepTheirAlpha() {
        assertEquals("#80010203", KeyboardAppearancePreferences.encodeColor(0x80010203.toInt()))
    }
}
