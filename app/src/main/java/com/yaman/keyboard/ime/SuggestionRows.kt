package com.yaman.keyboard.ime

/** The shared ranked list is split into four older top suggestions and three newest middle suggestions. */
data class SuggestionRows(val compact: List<String>, val expanded: List<String>)

fun splitSuggestionRows(candidates: List<String>): SuggestionRows {
    val newestFirst = candidates.asSequence().filter { it.isNotBlank() }.distinct().take(7).toList()
    return SuggestionRows(compact = newestFirst.drop(3).take(4), expanded = newestFirst.take(3))
}

internal fun topSuggestionCandidates(
    candidates: List<String>,
    sevenSuggestions: Boolean,
    visibleSlots: Int,
    translationInputActive: Boolean = false,
): List<String> {
    val unique = candidates.asSequence().filter { it.isNotBlank() }.distinct().toList()
    if (translationInputActive) return unique.take(visibleSlots)
    return if (sevenSuggestions && unique.size > 4) splitSuggestionRows(unique).compact else unique.take(visibleSlots)
}

/** Child order for a horizontal row: newest stays centered; previous is physically right, third is left. */
internal fun middleSuggestionChildOrder(newestFirst: List<String>, rightToLeft: Boolean): List<String> {
    val newest = newestFirst.getOrNull(0)
    val previous = newestFirst.getOrNull(1)
    val third = newestFirst.getOrNull(2)
    val childOrder = if (rightToLeft) {
        listOf(previous, newest, third)
    } else {
        listOf(third, newest, previous)
    }
    return childOrder.filterNotNull()
}

internal fun suggestionActionForRow(isTopRow: Boolean, translationInputActive: Boolean = false): String =
    if (isTopRow && translationInputActive) "suggest_translation" else "suggest"

internal fun shouldShowExpandedSuggestionToolbar(
    sevenSuggestions: Boolean,
    hasInputText: Boolean,
    candidateCount: Int,
    translationPanelOpen: Boolean = false,
): Boolean = !translationPanelOpen && sevenSuggestions && hasInputText && candidateCount > 4
