package com.yaman.keyboard.ime

/** Keeps the next Japanese reading prefix separate from the last accepted word without adding a space. */
internal data class JapaneseSuggestionQuery(
    val prefix: String,
    val contextBefore: String,
)

internal class JapaneseSuggestionInputState {
    private var acceptedTextBeforeCursor: String? = null

    fun recordAccepted(contextBefore: String, suggestion: String) {
        acceptedTextBeforeCursor = (contextBefore + suggestion).takeIf { suggestion.isNotEmpty() }
    }

    /** Returns the active suffix after the last chosen word, or clears the boundary if the caret left it. */
    fun query(beforeCursor: String): JapaneseSuggestionQuery? {
        val acceptedText = acceptedTextBeforeCursor ?: return null
        if (!beforeCursor.startsWith(acceptedText)) {
            reset()
            return null
        }
        val suffix = beforeCursor.substring(acceptedText.length)
        val prefix = suggestionPrefix(suffix, Lang.JA)
        return JapaneseSuggestionQuery(
            prefix = prefix,
            contextBefore = beforeCursor.dropLast(prefix.length),
        )
    }

    fun reset() {
        acceptedTextBeforeCursor = null
    }
}
