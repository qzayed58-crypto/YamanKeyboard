package com.yaman.keyboard.ime

internal object SuggestionRepeatPolicy {
    const val PREFERENCE_KEY = "suggestion_repeat_count"
    const val DEFAULT_COUNT = 10
    const val MIN_COUNT = 1
    const val MAX_COUNT = 1000

    fun normalizeCount(value: Int): Int = value.coerceIn(MIN_COUNT, MAX_COUNT)

    fun repeatedText(suggestion: String, count: Int): String {
        val normalizedSuggestion = suggestion.trim()
        if (normalizedSuggestion.isEmpty()) return ""
        return List(normalizeCount(count)) { normalizedSuggestion }.joinToString(" ")
    }

    /** The text of each separately sent copy: the suggestion without surrounding whitespace. */
    fun separateMessageText(suggestion: String): String = suggestion.trim()

    /**
     * A copy counts as sent when the host field shrank after Enter. A length below zero means the host
     * does not expose its text, so only the fixed wait applies.
     */
    fun isMessageSent(lengthAfterCommit: Int, lengthNow: Int): Boolean =
        lengthAfterCommit < 0 || lengthNow < 0 || lengthNow < lengthAfterCommit

    fun insertionDestination(
        activePanel: String?,
        googleSearchActive: Boolean,
        translationInputActive: Boolean,
        clipboardReturnPanel: String? = null,
    ): SuggestionRepeatDestination = when {
        googleSearchActive && (activePanel == "google" || (activePanel == "clip" && clipboardReturnPanel == "google")) ->
            SuggestionRepeatDestination.GOOGLE_SEARCH
        activePanel == "ai" -> SuggestionRepeatDestination.AI
        (activePanel == "translate" && translationInputActive) ||
            (activePanel == "clip" && clipboardReturnPanel == "translate") -> SuggestionRepeatDestination.TRANSLATION
        else -> SuggestionRepeatDestination.HOST
    }
}

internal enum class SuggestionRepeatDestination { HOST, TRANSLATION, GOOGLE_SEARCH, AI }
