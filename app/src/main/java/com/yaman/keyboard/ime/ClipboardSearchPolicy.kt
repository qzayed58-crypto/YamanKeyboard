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
    const val ADDITIONAL_PAGE_SIZE = 100

    fun <T> topEntries(
        entries: List<T>,
        comparator: Comparator<T>,
        visibleLimit: Int = INITIAL_VISIBLE_COUNT,
    ): List<T> {
        if (entries.isEmpty() || visibleLimit <= 0) return emptyList()
        val indexedOrder = Comparator<Int> { left, right ->
            val order = comparator.compare(entries[left], entries[right])
            if (order != 0) order else left.compareTo(right)
        }
        val candidates = java.util.PriorityQueue<Int>(visibleLimit, indexedOrder.reversed())
        for (index in entries.indices) {
            if (candidates.size < visibleLimit) {
                candidates.add(index)
            } else if (indexedOrder.compare(index, candidates.peek()) < 0) {
                candidates.poll()
                candidates.add(index)
            }
        }
        return candidates.toList().sortedWith(indexedOrder).map(entries::get)
    }

    fun hasMore(entries: List<*>, visibleCount: Int): Boolean = entries.size > visibleCount.coerceAtLeast(0)

    /**
     * حد العرض أثناء البحث: البحث يبحث في الحافظة كاملة، في أي شيء
     * نُسخ مسبقاً، دون حاجة لفتح زر المزيد أولاً. بلا بحث يبقى حد
     * الصفحات كما هو (الأخيرة أولاً ثم المزيد).
     */
    fun visibleLimitForSearch(query: String, totalEntries: Int, currentVisibleLimit: Int): Int =
        if (query.isBlank()) currentVisibleLimit else totalEntries.coerceAtLeast(0)

    fun nextVisibleLimit(currentVisibleLimit: Int, totalEntries: Int): Int =
        (currentVisibleLimit.coerceAtLeast(0).toLong() + ADDITIONAL_PAGE_SIZE)
            .coerceAtMost(totalEntries.coerceAtLeast(0).toLong())
            .toInt()
}

internal object ToolbarSearchTogglePolicy {
    /** The assistant shares the search panel: pressing the other button switches instead of closing. */
    fun shouldCloseSearch(
        activePanel: String?,
        searchSessionActive: Boolean,
        assistantOpen: Boolean = false,
        assistantPressed: Boolean = false,
    ): Boolean = activePanel == "google" && searchSessionActive && assistantOpen == assistantPressed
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
