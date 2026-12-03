package com.yaman.keyboard.ime

import android.graphics.Color
import java.util.Locale

/** Resolved colors for the independently configurable keyboard surfaces. */
internal data class KeyboardAppearanceColors(
    val suggestionText: Int,
    val suggestionBackground: Int,
    val toolGlyph: Int,
    val toolbarBackground: Int,
    val numberKeyBackground: Int,
    val numberKeyGlyph: Int,
    val letterSymbolGlyph: Int,
    val letterSymbolKeyBackground: Int,
    val bottomButtonBackground: Int,
    val bottomButtonGlyph: Int,
) {
    fun keyUsesBottomColors(action: KeyAction?): Boolean = action == KeyAction.Backspace ||
        action == KeyAction.ToggleSymbolPage || action == KeyAction.ToggleSymbolShift

    private fun isNumberKey(key: Key?): Boolean = key?.action is KeyAction.Text &&
        key.label.isNotEmpty() && key.label.all { it.isDigit() }

    fun keyBackground(rowIndex: Int, lastRowIndex: Int, key: Key? = null): Int = when {
        keyUsesBottomColors(key?.action) -> bottomButtonBackground
        isNumberKey(key) || rowIndex == 0 -> numberKeyBackground
        rowIndex == lastRowIndex -> bottomButtonBackground
        else -> letterSymbolKeyBackground
    }

    fun keyGlyph(rowIndex: Int, lastRowIndex: Int, key: Key? = null): Int = when {
        keyUsesBottomColors(key?.action) -> bottomButtonGlyph
        isNumberKey(key) || rowIndex == 0 -> numberKeyGlyph
        rowIndex == lastRowIndex -> bottomButtonGlyph
        else -> letterSymbolGlyph
    }

    companion object {
        fun resolve(theme: KeyboardColors, preferences: KeyboardPreferences) = KeyboardAppearanceColors(
            suggestionText = preferences.suggestionTextColor ?: theme.text,
            suggestionBackground = preferences.suggestionBackgroundColor ?: theme.background,
            toolGlyph = preferences.toolGlyphColor ?: theme.text,
            toolbarBackground = preferences.toolbarBackgroundColor ?: theme.background,
            numberKeyBackground = preferences.numberKeyBackgroundColor ?: theme.key,
            numberKeyGlyph = preferences.numberKeyGlyphColor ?: theme.text,
            letterSymbolGlyph = preferences.letterSymbolGlyphColor ?: theme.text,
            letterSymbolKeyBackground = preferences.letterSymbolKeyBackgroundColor ?: theme.key,
            bottomButtonBackground = preferences.bottomButtonBackgroundColor ?: theme.special,
            bottomButtonGlyph = preferences.bottomButtonGlyphColor ?: theme.text,
        )
    }
}

/** Device-local preference keys and color serialization for keyboard appearance controls. */
internal object KeyboardAppearancePreferences {
    const val BACKGROUND_IMAGE_ALL_SURFACES = "keyboard_background_image_all_surfaces"
    const val SUGGESTION_TEXT = "appearance_suggestion_text_color"
    const val SUGGESTION_BACKGROUND = "appearance_suggestion_background_color"
    const val TOOL_GLYPH = "appearance_tool_glyph_color"
    const val TOOLBAR_BACKGROUND = "appearance_toolbar_background_color"
    const val NUMBER_KEY_BACKGROUND = "appearance_number_key_background_color"
    const val NUMBER_KEY_GLYPH = "appearance_number_key_glyph_color"
    const val LETTER_SYMBOL_GLYPH = "appearance_letter_symbol_glyph_color"
    const val LETTER_SYMBOL_KEY_BACKGROUND = "appearance_letter_symbol_key_background_color"
    const val BOTTOM_BUTTON_BACKGROUND = "appearance_bottom_button_background_color"
    const val BOTTOM_BUTTON_GLYPH = "appearance_bottom_button_glyph_color"

    val colorKeys = setOf(
        SUGGESTION_TEXT,
        SUGGESTION_BACKGROUND,
        TOOL_GLYPH,
        TOOLBAR_BACKGROUND,
        NUMBER_KEY_BACKGROUND,
        NUMBER_KEY_GLYPH,
        LETTER_SYMBOL_GLYPH,
        LETTER_SYMBOL_KEY_BACKGROUND,
        BOTTOM_BUTTON_BACKGROUND,
        BOTTOM_BUTTON_GLYPH,
    )

    val resetPreferenceKeys: Set<String>
        get() = colorKeys + setOf(
            KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH,
            BACKGROUND_IMAGE_ALL_SURFACES,
        )

    fun resetPreferences(removePreference: (String) -> Unit) {
        resetPreferenceKeys.forEach(removePreference)
    }

    fun parseColor(value: String?): Int? = value?.let { stored ->
        runCatching { Color.parseColor(stored) }.getOrNull()
    }

    fun encodeColor(color: Int): String = String.format(Locale.ROOT, "#%08X", color)

    fun describeColor(color: Int?): String = when (color) {
        null -> ""
        Color.TRANSPARENT -> "شفاف"
        else -> String.format(Locale.ROOT, "#%06X", color and 0x00FFFFFF)
    }

    /** Keeps the selected background color, but lets its wallpaper show through at the chosen strength. */
    fun overImage(color: Int, overlayAlpha: Int): Int {
        val sourceAlpha = color ushr 24 and 0xFF
        val alpha = sourceAlpha * overlayAlpha.coerceIn(0, 255) / 255
        return if (alpha == 0) Color.TRANSPARENT else (color and 0x00FFFFFF) or (alpha shl 24)
    }
}
