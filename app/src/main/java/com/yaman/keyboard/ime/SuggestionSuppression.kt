package com.yaman.keyboard.ime

import java.util.Locale

/** Temporary, in-memory hiding of deleted suggestions for the current input context only. */
internal class SuggestionSuppressionState {
    private var contextKey: String? = null
    private val hidden = linkedSetOf<String>()

    fun updateContext(nextContextKey: String) {
        if (contextKey != nextContextKey) {
            contextKey = nextContextKey
            hidden.clear()
        }
    }

    fun suppress(candidate: String) {
        candidate.trim().lowercase(Locale.ROOT).takeIf(String::isNotBlank)?.let(hidden::add)
    }

    fun isSuppressed(candidate: String): Boolean = candidate.trim().lowercase(Locale.ROOT) in hidden

    fun hiddenCandidates(): Set<String> = hidden.toSet()

    /** A manually retyped full word or phrase makes that suggestion eligible again. */
    fun clearIfWritten(textBeforeCursor: String) {
        val typed = textBeforeCursor.trimEnd().lowercase(Locale.ROOT)
        hidden.removeAll { candidate ->
            typed.endsWith(candidate) &&
                (typed.length == candidate.length || typed[typed.length - candidate.length - 1].isWhitespace())
        }
    }
}

/** Mirrors the context window used by the one shared local continuation learner. */
internal fun suggestionContextKey(text: String, language: Lang): String {
    val prefix = Regex("[\\p{L}][\\p{L}\\p{M}'’]*$").find(text)?.value.orEmpty()
    val context = if (prefix.isEmpty()) text else text.dropLast(prefix.length)
    val maxWords = if (language == Lang.AR) 3 else 2
    return Regex("[\\p{L}][\\p{L}\\p{M}'’]*").findAll(context)
        .map { it.value.lowercase(Locale.ROOT) }
        .filter { isSuggestionLanguageText(it, language) }
        .toList()
        .takeLast(maxWords)
        .joinToString(" ")
}
