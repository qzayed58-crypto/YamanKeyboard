package com.yaman.keyboard.ime

/** Keeps the seven-choice keyboard suggestion set available while search is open. */
internal object GoogleSearchSuggestionsPolicy {
    const val VISIBLE_COUNT = 7
    const val TOP_ROW_COUNT = 4
    const val MIDDLE_ROW_COUNT = 3

    fun snapshot(suggestions: List<String>): List<String> = suggestions.take(VISIBLE_COUNT)

    fun suggestionsForQuery(
        query: String,
        selectionStart: Int,
        selectionEnd: Int,
        initialSuggestions: () -> List<String>,
        suggestionsForText: (String) -> List<String>,
    ): List<String> {
        val beforeCursor = textBeforeCursor(query, selectionStart, selectionEnd) ?: return emptyList()
        val suggestions = if (query.isEmpty()) initialSuggestions() else suggestionsForText(beforeCursor)
        return snapshot(suggestions)
    }

    fun textBeforeCursor(query: String, selectionStart: Int, selectionEnd: Int): String? {
        val start = selectionStart.takeIf { it in 0..query.length } ?: query.length
        val end = selectionEnd.takeIf { it in 0..query.length } ?: start
        if (start != end) return null
        return query.substring(0, start)
    }
}
