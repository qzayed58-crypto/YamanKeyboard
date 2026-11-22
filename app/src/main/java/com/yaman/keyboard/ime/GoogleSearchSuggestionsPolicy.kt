package com.yaman.keyboard.ime

/** Keeps the same four-choice suggestion row visible while Google is open. */
internal object GoogleSearchSuggestionsPolicy {
    const val VISIBLE_COUNT = 4

    fun snapshot(suggestions: List<String>): List<String> = suggestions.take(VISIBLE_COUNT)
}
