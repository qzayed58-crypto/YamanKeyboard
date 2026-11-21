package com.yaman.keyboard.ime

/** Replaces only the typed word prefix in the translation field and leaves one separator after the choice. */
internal data class TranslationSuggestionReplacementPlan(
    val text: String,
    val cursorPosition: Int,
    val contextBefore: String,
)

internal fun translationSuggestionReplacementPlan(
    draft: String,
    selectionStart: Int,
    selectionEnd: Int,
    suggestion: String,
): TranslationSuggestionReplacementPlan {
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, draft.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(0, draft.length)
    val typedPrefix = if (start == end) suggestionPrefix(draft.substring(0, start)) else ""
    val replaceStart = start - typedPrefix.length
    val afterCursor = draft.substring(end)
    val chosen = suggestion.trimEnd()
    val contextBefore = draft.substring(0, replaceStart)
    if (chosen.isEmpty()) return TranslationSuggestionReplacementPlan(draft, end, contextBefore)

    val trailingSpace = if (afterCursor.firstOrNull() == ' ') "" else " "
    val inserted = chosen + trailingSpace
    val updatedText = draft.substring(0, replaceStart) + inserted + afterCursor
    // Place the cursor after the new separator, whether it was inserted or already present.
    return TranslationSuggestionReplacementPlan(
        text = updatedText,
        cursorPosition = replaceStart + chosen.length + 1,
        contextBefore = contextBefore,
    )
}
