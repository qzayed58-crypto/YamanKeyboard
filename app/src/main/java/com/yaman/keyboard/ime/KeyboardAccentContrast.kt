package com.yaman.keyboard.ime

/** Keeps a white icon readable while preserving the selected theme's accent hue. */
internal object KeyboardAccentContrast {
    private const val MIN_WHITE_CONTRAST = 4.5
    private const val WHITE = 0xFFFFFFFF.toInt()

    fun forWhiteGlyph(accent: Int): Int {
        val opaqueAccent = 0xFF000000.toInt() or (accent and 0x00FFFFFF)
        if (contrastRatio(opaqueAccent, WHITE) >= MIN_WHITE_CONTRAST) return opaqueAccent

        var low = 0.0
        var high = 1.0
        repeat(28) {
            val middle = (low + high) / 2.0
            if (contrastRatio(blendTowardBlack(opaqueAccent, middle), WHITE) >= MIN_WHITE_CONTRAST) {
                high = middle
            } else {
                low = middle
            }
        }
        return blendTowardBlack(opaqueAccent, high)
    }

    fun contrastRatio(background: Int, foreground: Int): Double {
        val first = relativeLuminance(background)
        val second = relativeLuminance(foreground)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun blendTowardBlack(color: Int, amount: Double): Int {
        val scale = 1.0 - amount
        val red = (((color ushr 16) and 0xFF) * scale).toInt().coerceIn(0, 255)
        val green = (((color ushr 8) and 0xFF) * scale).toInt().coerceIn(0, 255)
        val blue = ((color and 0xFF) * scale).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (red shl 16) or (green shl 8) or blue
    }

    private fun relativeLuminance(color: Int): Double {
        val red = linearChannel((color ushr 16) and 0xFF)
        val green = linearChannel((color ushr 8) and 0xFF)
        val blue = linearChannel(color and 0xFF)
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue
    }

    private fun linearChannel(channel: Int): Double {
        val normalized = channel / 255.0
        return if (normalized <= 0.04045) normalized / 12.92 else Math.pow((normalized + 0.055) / 1.055, 2.4)
    }
}
