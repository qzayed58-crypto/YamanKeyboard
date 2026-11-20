package com.yaman.keyboard.ime

import java.util.Locale

/** Tracks explicit dismissals locally; rendering or refreshing the row never changes counts. */
internal class ArabicSuggestionDismissals(
    private val threshold: Int = DEFAULT_THRESHOLD,
    private val maxStoredPhrases: Int = MAX_STORED_PHRASES,
) {
    private val counts = linkedMapOf<String, Int>()
    private val hiddenForAttempt = linkedSetOf<String>()
    private val countedForAttempt = linkedSetOf<String>()
    private val visiblePhrases = linkedSetOf<String>()
    private var attemptContext: String? = null

    fun display(context: String, suggestions: List<String>) {
        val key = context.trim()
        if (attemptContext != key) beginAttempt(key)
        visiblePhrases.clear()
        suggestions.mapNotNull(::normalizePhrase)
            .filterNot { it in hiddenForAttempt || (counts[it] ?: 0) >= threshold }
            .forEach(visiblePhrases::add)
    }

    /** Called only when the user types onward or accepts a different suggestion. */
    fun dismissVisibleExcept(accepted: String? = null): Boolean {
        val acceptedPhrase = accepted?.let(::normalizePhrase)
        var changed = false
        visiblePhrases.forEach { phrase ->
            if (phrase == acceptedPhrase) return@forEach
            hiddenForAttempt += phrase
            if (countedForAttempt.add(phrase)) {
                counts[phrase] = ((counts[phrase] ?: 0) + 1).coerceAtMost(threshold)
                changed = true
            }
        }
        visiblePhrases.clear()
        trimCounts()
        return changed
    }

    fun hiddenPhrases(): Set<String> = buildSet {
        addAll(hiddenForAttempt)
        counts.filterValues { it >= threshold }.keys.forEach(::add)
    }

    fun dismissalCounts(): Map<String, Int> = counts.toMap()

    fun restore(restored: Map<String, Int>) {
        counts.clear()
        restored.forEach { (rawPhrase, count) ->
            val phrase = normalizePhrase(rawPhrase)
            if (phrase != null && count > 0) counts[phrase] = count.coerceAtMost(threshold)
        }
        trimCounts()
    }

    fun finishAttempt() {
        attemptContext = null
        hiddenForAttempt.clear()
        countedForAttempt.clear()
        visiblePhrases.clear()
    }

    private fun beginAttempt(context: String) {
        attemptContext = context
        hiddenForAttempt.clear()
        countedForAttempt.clear()
        visiblePhrases.clear()
    }

    private fun trimCounts() {
        while (counts.size > maxStoredPhrases) {
            val evict = counts.entries.firstOrNull { it.value < threshold }?.key ?: counts.keys.firstOrNull() ?: return
            counts.remove(evict)
        }
    }

    private fun normalizePhrase(value: String): String? {
        val phrase = value.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).joinToString(" ")
        val words = phrase.split(' ')
        return phrase.takeIf {
            words.size in 2..MAX_PHRASE_WORDS && words.all { word -> isSuggestionLanguageText(word, Lang.AR) }
        }
    }

    companion object {
        const val DEFAULT_THRESHOLD = 10
        private const val MAX_STORED_PHRASES = 1000
        private const val MAX_PHRASE_WORDS = 9
    }
}
