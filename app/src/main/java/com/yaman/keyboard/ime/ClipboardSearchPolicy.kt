package com.yaman.keyboard.ime

import java.text.Normalizer
import java.util.Locale

/** Local-only matching for the private clipboard history panel. */
internal object ClipboardSearchPolicy {
    const val SUGGESTION_LIMIT = 4
    private val NONSPACING_MARKS = Regex("\\p{Mn}+")

    fun matchingIndices(items: List<Pair<String, Boolean>>, query: String): List<Int> {
        return matchingIndices(items, normalizedTexts(items), query)
    }

    fun normalizedTexts(items: List<Pair<String, Boolean>>): List<String> = items.map { normalize(it.first) }

    fun matchingIndices(
        items: List<Pair<String, Boolean>>,
        normalizedTexts: List<String>,
        query: String,
    ): List<Int> {
        val needle = normalizedQuery(query)
        if (needle.isEmpty()) return items.indices.toList()
        return items.indices.filter { index -> matchesNormalizedText(normalizedTexts[index], needle) }
    }

    fun normalizedQuery(query: String): String = normalize(query).trim()

    fun matchesNormalizedText(normalizedText: String, normalizedQuery: String): Boolean =
        normalizedQuery.isEmpty() || normalizedText.contains(normalizedQuery)

    fun suggestions(values: List<String>): List<String> =
        values.asSequence().filter(String::isNotBlank).distinct().take(SUGGESTION_LIMIT).toList()

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace("ـ", "")
        .replace(NONSPACING_MARKS, "")
        .lowercase(Locale.ROOT)
}

internal object ClipboardPastePanelPolicy {
    const val PREFERENCE_KEY = "clipboard_auto_return"
    const val DEFAULT_AUTO_RETURN = false

    @Suppress("UNUSED_PARAMETER")
    fun shouldReturnToKeyboard(
        autoReturn: Boolean,
        returnPanel: String?,
    ): Boolean = autoReturn
}

internal object ClipboardHistoryDisplayPolicy {
    const val INITIAL_VISIBLE_COUNT = 10

    fun <T> topEntries(entries: List<T>, comparator: Comparator<T>): List<T> {
        val indexedOrder = Comparator<Int> { left, right ->
            val order = comparator.compare(entries[left], entries[right])
            if (order != 0) order else left.compareTo(right)
        }
        val candidates = java.util.PriorityQueue<Int>(INITIAL_VISIBLE_COUNT, indexedOrder.reversed())
        for (index in entries.indices) {
            if (candidates.size < INITIAL_VISIBLE_COUNT) {
                candidates.add(index)
            } else if (indexedOrder.compare(index, candidates.peek()) < 0) {
                candidates.poll()
                candidates.add(index)
            }
        }
        return candidates.toList().sortedWith(indexedOrder).map(entries::get)
    }
}

internal object ToolbarSearchTogglePolicy {
    fun shouldCloseSearch(activePanel: String?, searchSessionActive: Boolean): Boolean =
        activePanel == "google" && searchSessionActive
}

internal object ClipboardPanelLayoutPolicy {
    const val MAX_TOTAL_SCREEN_FRACTION = 0.60f

    fun bodyHeight(
        screenHeightPx: Int,
        fixedHeaderHeightPx: Int,
        requestedBodyHeightPx: Int,
    ): Int {
        val maxBodyHeight = (screenHeightPx * MAX_TOTAL_SCREEN_FRACTION).toInt() - fixedHeaderHeightPx
        return requestedBodyHeightPx.coerceAtMost(maxBodyHeight.coerceAtLeast(0))
    }
}
