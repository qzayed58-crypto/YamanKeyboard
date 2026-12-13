package com.yaman.keyboard.ime

/** Supplies madd-marked writing suggestions only when the selected Quran text style is Imla'i. */
internal object QuranMuqattaatSuggestionPolicy {
    private const val MAX_TYPED_PREFIX_LENGTH = 16

    private val markedFormsByPlainInput = mapOf(
        "الم" to "ال\u0653م\u0653",
        "المص" to "ال\u0653م\u0653ص\u0653",
        "الر" to "ال\u0653ر",
        "المر" to "ال\u0653م\u0653ر",
        "كهيعص" to "ك\u0653هيع\u0653ص\u0653",
        "طسم" to "طس\u0653م\u0653",
        "طس" to "طس\u0653",
        "يس" to "يس\u0653",
        "ص" to "ص\u0653",
        "حم" to "حم\u0653",
        "عسق" to "ع\u0653س\u0653ق\u0653",
        "ق" to "ق\u0653",
        "ن" to "ن\u0653",
    )

    fun suggestionFor(typedPrefix: String, quranTextStyle: String?): String? {
        if (!QuranTextStyles.isSimple(quranTextStyle)) return null
        if (typedPrefix.isEmpty() || typedPrefix.length > MAX_TYPED_PREFIX_LENGTH) return null
        markedFormsByPlainInput[typedPrefix]?.let { return it }
        if (typedPrefix.none(::isCombiningMark)) return null
        val markedForm = markedFormsByPlainInput[normalizeArabicSuggestionPrefix(typedPrefix)] ?: return null
        return markedForm.takeUnless { it == typedPrefix }
    }

    private fun isCombiningMark(char: Char): Boolean = when (Character.getType(char.code)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }
}
