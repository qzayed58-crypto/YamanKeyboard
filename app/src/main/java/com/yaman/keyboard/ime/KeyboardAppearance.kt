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
        fun resolve(theme: KeyboardColors, preferences: KeyboardPreferences): KeyboardAppearanceColors {
            val backgroundOverride = preferences.keyboardBackgroundColor?.takeIf {
                preferences.keyboardBackgroundImageAllSurfaces && preferences.keyboardBackgroundImagePath.isBlank()
            }
            return KeyboardAppearanceColors(
                suggestionText = preferences.suggestionTextColor ?: theme.text,
                suggestionBackground = backgroundOverride ?: preferences.suggestionBackgroundColor ?: theme.background,
                toolGlyph = preferences.toolGlyphColor ?: theme.text,
                toolbarBackground = backgroundOverride ?: preferences.toolbarBackgroundColor ?: theme.background,
                numberKeyBackground = backgroundOverride ?: preferences.numberKeyBackgroundColor ?: theme.key,
                numberKeyGlyph = preferences.numberKeyGlyphColor ?: theme.text,
                letterSymbolGlyph = preferences.letterSymbolGlyphColor ?: theme.text,
                letterSymbolKeyBackground = backgroundOverride ?: preferences.letterSymbolKeyBackgroundColor ?: theme.key,
                bottomButtonBackground = backgroundOverride ?: preferences.bottomButtonBackgroundColor ?: theme.special,
                bottomButtonGlyph = preferences.bottomButtonGlyphColor ?: theme.text,
            )
        }
    }
}

/** Device-local preference keys and color serialization for keyboard appearance controls. */
internal object KeyboardAppearancePreferences {
    const val BACKGROUND_IMAGE_ALL_SURFACES = "keyboard_background_image_all_surfaces"
    const val KEYBOARD_BACKGROUND_COLOR = "keyboard_background_color"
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

    /** Fifty opaque choices covering warm, cool, saturated, pastel, and neutral colors. */
    val keyboardBackgroundPalette: List<Int> = listOf(
        0xFFB91C1C.toInt(), 0xFFDC2626.toInt(), 0xFFEF4444.toInt(), 0xFFF87171.toInt(), 0xFFFB7185.toInt(),
        0xFFE11D48.toInt(), 0xFFBE123C.toInt(), 0xFFF97316.toInt(), 0xFFEA580C.toInt(), 0xFFC2410C.toInt(),
        0xFFF59E0B.toInt(), 0xFFD97706.toInt(), 0xFFFBBF24.toInt(), 0xFFFDE047.toInt(), 0xFFFACC15.toInt(),
        0xFFA3E635.toInt(), 0xFF84CC16.toInt(), 0xFF65A30D.toInt(), 0xFF22C55E.toInt(), 0xFF16A34A.toInt(),
        0xFF15803D.toInt(), 0xFF059669.toInt(), 0xFF10B981.toInt(), 0xFF34D399.toInt(), 0xFF14B8A6.toInt(),
        0xFF0D9488.toInt(), 0xFF06B6D4.toInt(), 0xFF0891B2.toInt(), 0xFF22D3EE.toInt(), 0xFF67E8F9.toInt(),
        0xFF38BDF8.toInt(), 0xFF0EA5E9.toInt(), 0xFF0284C7.toInt(), 0xFF3B82F6.toInt(), 0xFF2563EB.toInt(),
        0xFF1D4ED8.toInt(), 0xFF4F46E5.toInt(), 0xFF4338CA.toInt(), 0xFF312E81.toInt(), 0xFF1E3A8A.toInt(),
        0xFF6D28D9.toInt(), 0xFF7C3AED.toInt(), 0xFF8B5CF6.toInt(), 0xFFA855F7.toInt(), 0xFFC026D3.toInt(),
        0xFFD946EF.toInt(), 0xFFEC4899.toInt(), 0xFF8B5E3C.toInt(), 0xFF78716C.toInt(), 0xFFFFFFFF.toInt(),
    )

    val colorKeys = setOf(
        KEYBOARD_BACKGROUND_COLOR,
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
