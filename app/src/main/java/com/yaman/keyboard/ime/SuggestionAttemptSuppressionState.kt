package com.yaman.keyboard.ime

/** In-memory per-word-attempt suppression for suggestions that were shown but not selected. */
internal class SuggestionAttemptSuppressionState {
    private data class CandidateKey(val language: Lang, val identity: String)

    private val ignored = linkedMapOf<CandidateKey, String>()
    private var visible = linkedMapOf<CandidateKey, String>()

    fun recordDisplayed(candidates: Iterable<String>, language: Lang) {
        visible = linkedMapOf()
        candidates.forEach { candidate ->
            val text = candidate.trim()
            if (isLearnableSuggestionWord(text, language)) {
                val key = CandidateKey(language, suggestionIdentityKey(text, language))
                visible.putIfAbsent(key, text)
            }
        }
    }

    /** A typed prefix narrows suggestions; it must not hide candidates that still match it. */
    fun noteManualInput(text: String, language: Lang) {
        text.forEach { char ->
            if (isBoundary(char)) {
                resetAttempt()
            } else {
                visible.forEach { (key, value) -> if (key.language == language) ignored.putIfAbsent(key, value) }
                visible = linkedMapOf()
            }
        }
    }

    fun suppressedCandidates(
        language: Lang,
        currentPrefix: String = "",
        matchesByReading: ((String, String) -> Boolean)? = null,
    ): Set<String> =
        ignored.asSequence()
            .filter { (key, value) -> key.language == language && !stillMatches(value, language, currentPrefix, matchesByReading) }
            .map { it.value }
            .toSet()

    fun isSuppressed(
        candidate: String,
        language: Lang,
        currentPrefix: String = "",
        matchesByReading: ((String, String) -> Boolean)? = null,
    ): Boolean {
        val key = CandidateKey(language, suggestionIdentityKey(candidate, language))
        return key in ignored && !stillMatches(candidate, language, currentPrefix, matchesByReading)
    }

    fun resetAttempt() {
        ignored.clear()
        visible.clear()
    }

    private fun stillMatches(
        candidate: String,
        language: Lang,
        currentPrefix: String,
        matchesByReading: ((String, String) -> Boolean)?,
    ): Boolean {
        val prefixKey = suggestionIdentityKey(currentPrefix, language)
        if (prefixKey.isEmpty()) return false
        if (language == Lang.ZH) return true
        if (language == Lang.JA) return matchesByReading?.invoke(candidate, currentPrefix) == true
        return suggestionIdentityKey(candidate, language).startsWith(prefixKey)
    }

    private fun isBoundary(char: Char): Boolean =
        char.isWhitespace() || char in ".,!?:;،؛؟()[]{}\"'"
}
