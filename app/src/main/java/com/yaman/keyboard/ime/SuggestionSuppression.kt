package com.yaman.keyboard.ime

import java.util.Locale

/** Local hidden suggestions remain suppressed until their full text is manually typed. */
internal class SuggestionSuppressionState(initiallySuppressed: Iterable<String> = emptyList()) {
    private val hidden = linkedSetOf<String>()
    private val manualInput = StringBuilder()

    init {
        load(initiallySuppressed)
    }

    fun load(candidates: Iterable<String>) {
        hidden.clear()
        candidates.map(::normalize).filter(String::isNotBlank).forEach(hidden::add)
        resetManualProgress()
    }

    fun suppress(candidate: String): Boolean {
        val normalized = normalize(candidate)
        if (normalized.isBlank()) return false
        resetManualProgress()
        return hidden.add(normalized)
    }

    fun isSuppressed(candidate: String): Boolean = normalize(candidate) in hidden

    /** The user wrote the word himself again: it may be suggested anew. */
    fun clear(candidate: String): Boolean = hidden.remove(normalize(candidate))

    fun hiddenCandidates(): Set<String> = hidden.toSet()

    /** Only text entered through manual key input is recorded; selection, paste and dictation do not count. */
    fun noteManualInput(text: String): Boolean {
        var changed = false
        text.forEach { char ->
            if (isBoundary(char)) changed = clearCompletedSuggestion() || changed
            manualInput.append(char)
            if (manualInput.length > MAX_MANUAL_INPUT) {
                manualInput.delete(0, manualInput.length - MAX_MANUAL_INPUT)
            }
        }
        return changed
    }

    fun resetManualProgress() {
        manualInput.setLength(0)
    }

    private fun clearCompletedSuggestion(): Boolean {
        val typed = manualInput.toString().trimEnd().lowercase(Locale.ROOT)
        if (typed.isEmpty()) return false
        val completed = hidden.filter { candidate ->
            typed.endsWith(candidate) &&
                (typed.length == candidate.length || isBoundary(typed[typed.length - candidate.length - 1]))
        }.toSet()
        return hidden.removeAll(completed)
    }

    private fun normalize(candidate: String): String = candidate.trim().lowercase(Locale.ROOT)

    private fun isBoundary(char: Char): Boolean =
        char.isWhitespace() || char in ".,!?:;،؛؟()[]{}\""

    companion object {
        private const val MAX_MANUAL_INPUT = 2048
    }
}
