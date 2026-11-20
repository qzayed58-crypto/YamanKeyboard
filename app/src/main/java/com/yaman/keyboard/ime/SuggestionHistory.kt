package com.yaman.keyboard.ime

/** Preserve the exact saved recency order, then use local frequency counts to fill missing migration slots. */
internal fun expandRecentSuggestionHistory(
    recent: List<String>,
    counts: Map<String, Int>,
    limit: Int = 7,
): List<String> {
    val result = recent.asSequence().filter(String::isNotBlank).distinct().take(limit).toMutableList()
    for ((candidate, _) in counts.entries.sortedByDescending { it.value }) {
        if (result.size >= limit) break
        if (candidate.isNotBlank() && candidate !in result) result += candidate
    }
    return result
}
