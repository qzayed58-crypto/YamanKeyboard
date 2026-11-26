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

    /** A manually entered letter skips every suggestion the user could see at that moment. */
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

    fun suppressedCandidates(language: Lang): Set<String> =
        ignored.filterKeys { it.language == language }.values.toSet()

    fun isSuppressed(candidate: String, language: Lang): Boolean =
        CandidateKey(language, suggestionIdentityKey(candidate, language)) in ignored

    fun resetAttempt() {
        ignored.clear()
        visible.clear()
    }

    private fun isBoundary(char: Char): Boolean =
        char.isWhitespace() || char in ".,!?:;،؛؟()[]{}\"'"
}
