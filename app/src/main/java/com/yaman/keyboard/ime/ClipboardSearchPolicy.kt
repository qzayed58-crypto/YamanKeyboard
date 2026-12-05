package com.yaman.keyboard.ime

import java.text.Normalizer
import java.util.Locale

/** Local-only matching for the private clipboard history panel. */
internal object ClipboardSearchPolicy {
    const val SUGGESTION_LIMIT = 4

    fun matchingIndices(items: List<Pair<String, Boolean>>, query: String): List<Int> {
        val needle = normalize(query).trim()
        if (needle.isEmpty()) return items.indices.toList()
        return items.indices.filter { index -> normalize(items[index].first).contains(needle) }
    }

    fun suggestions(values: List<String>): List<String> =
        values.asSequence().filter(String::isNotBlank).distinct().take(SUGGESTION_LIMIT).toList()

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace("ـ", "")
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)
}
