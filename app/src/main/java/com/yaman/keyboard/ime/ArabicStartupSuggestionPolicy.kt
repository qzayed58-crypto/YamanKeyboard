package com.yaman.keyboard.ime

/** Fixed first row for a fresh Arabic keyboard, listed in user-facing right-to-left order. */
internal object ArabicStartupSuggestionPolicy {
    val INITIAL_ROW: List<String> = listOf("لا", "إله", "إلا", "الله")

    data class Resolution(
        val candidates: List<String>,
        val usedFixedInitialRow: Boolean,
    )

    inline fun resolve(
        language: Lang,
        hasInputText: Boolean,
        isNormalKeyboard: Boolean,
        lookup: () -> List<String>,
    ): Resolution {
        return if (language == Lang.AR && !hasInputText && isNormalKeyboard) {
            Resolution(INITIAL_ROW, usedFixedInitialRow = true)
        } else {
            Resolution(lookup(), usedFixedInitialRow = false)
        }
    }

    /** The RTL row renders list index 0 on the user's right; keep the fixed row intact. */
    fun visibleOrder(
        candidates: List<String>,
        isArabic: Boolean,
        hasInputText: Boolean,
        translationSuggestionsActive: Boolean,
        sevenSuggestions: Boolean,
        candidateCount: Int,
    ): List<String> {
        val isFixedInitialRow = isArabic && !hasInputText && candidates == INITIAL_ROW
        val moveFirstToSecond = isArabic && !translationSuggestionsActive &&
            (!sevenSuggestions || candidateCount <= 4) && !isFixedInitialRow
        if (!moveFirstToSecond || candidates.size < 2) return candidates
        return candidates.toMutableList().apply {
            val first = removeAt(0)
            add(1, first)
        }
    }
}
