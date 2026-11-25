package com.yaman.keyboard.ime

/** Keeps the seven-choice keyboard suggestion set available while search is open. */
internal object GoogleSearchSuggestionsPolicy {
    const val VISIBLE_COUNT = 7
    const val TOP_ROW_COUNT = 4
    const val MIDDLE_ROW_COUNT = 3

    fun snapshot(suggestions: List<String>): List<String> = suggestions.take(VISIBLE_COUNT)
}
