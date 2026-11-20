package com.yaman.keyboard.ime

/** The optional seven-suggestion layout keeps four compact choices above three toolbar choices. */
data class SuggestionRows(val compact: List<String>, val expanded: List<String>)

fun splitSuggestionRows(candidates: List<String>): SuggestionRows {
    val unique = candidates.asSequence().filter { it.isNotBlank() }.distinct().take(7).toList()
    return SuggestionRows(compact = unique.take(4), expanded = unique.drop(4).take(3))
}

internal fun shouldShowExpandedSuggestionToolbar(sevenSuggestions: Boolean, hasInputText: Boolean, candidateCount: Int): Boolean =
    sevenSuggestions && hasInputText && candidateCount > 4
