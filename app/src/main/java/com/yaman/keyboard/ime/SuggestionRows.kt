package com.yaman.keyboard.ime

/** The shared ranked list is split into four older top suggestions and three newest middle suggestions. */
data class SuggestionRows(val compact: List<String>, val expanded: List<String>)

internal val SUGGESTION_LAYOUT_IDS = setOf(
    Lang.EN.id, Lang.AR.id, Lang.TR.id, Lang.ID.id, Lang.ZH.id, Lang.KO.id, Lang.JA.id, Lang.FR.id, Lang.ES.id,
)

@Suppress("UNUSED_PARAMETER")
internal fun defaultSuggestionCount(language: Lang): Int = 4

fun splitSuggestionRows(candidates: List<String>, preserveEmptySlots: Boolean = false): SuggestionRows {
    val newestFirst = if (preserveEmptySlots) {
        candidates.take(7)
    } else {
        candidates.asSequence().filter { it.isNotBlank() }.distinct().take(7).toList()
    }
    return SuggestionRows(compact = newestFirst.drop(3).take(4), expanded = newestFirst.take(3))
}

internal fun topSuggestionCandidates(
    candidates: List<String>,
    sevenSuggestions: Boolean,
    visibleSlots: Int,
    preserveEmptySlots: Boolean = false,
): List<String> {
    if (preserveEmptySlots) {
        val slots = candidates.take(7)
        val candidateCount = slots.count(String::isNotBlank)
        return if (sevenSuggestions && candidateCount > 4) {
            splitSuggestionRows(slots, preserveEmptySlots = true).compact
        } else slots.filter(String::isNotBlank).distinct().take(visibleSlots.coerceAtLeast(0))
    }
    val unique = candidates.asSequence().filter { it.isNotBlank() }.distinct().toList()
    return if (sevenSuggestions && unique.size > 4) splitSuggestionRows(unique).compact else unique.take(visibleSlots)
}

/** Translation shows the leading four ranked candidates without applying the seven-item row split. */
internal fun translationSuggestionCandidates(candidates: List<String>): List<String> =
    candidates.asSequence().filter { it.isNotBlank() }.distinct().take(4).toList()

/** Child order for a horizontal row: newest stays centered; previous is physically right, third is left. */
internal fun middleSuggestionChildOrder(
    newestFirst: List<String>,
    rightToLeft: Boolean,
    primaryLeft: Boolean = false,
): List<String> {
    val newest = newestFirst.getOrNull(0)
    val previous = newestFirst.getOrNull(1)
    val third = newestFirst.getOrNull(2)
    val childOrder = if (primaryLeft) {
        listOf(newest, previous, third)
    } else if (rightToLeft) {
        listOf(previous, newest, third)
    } else {
        listOf(third, newest, previous)
    }
    return childOrder.filterNotNull()
}

internal fun suggestionActionForRow(isTopRow: Boolean, translationInputActive: Boolean = false): String =
    if (translationInputActive) "suggest_translation" else "suggest"

internal fun shouldShowExpandedSuggestionToolbar(
    sevenSuggestions: Boolean,
    hasInputText: Boolean,
    candidateCount: Int,
    translationPanelOpen: Boolean = false,
): Boolean = !translationPanelOpen && sevenSuggestions && hasInputText && candidateCount > 4
