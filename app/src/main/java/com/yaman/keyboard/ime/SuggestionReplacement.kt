package com.yaman.keyboard.ime

private val SUGGESTION_PREFIX_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*$")

internal data class SuggestionReplacementPlan(
    val prefix: String,
    val contextBefore: String,
    val textToCommit: String,
) {
    val prefixLength: Int get() = prefix.length
}

internal fun suggestionPrefix(beforeCursor: String): String =
    SUGGESTION_PREFIX_REGEX.find(beforeCursor)?.value.orEmpty()

internal fun suggestionContextMayContinueWord(text: String): Boolean {
    val first = text.firstOrNull() ?: return false
    val category = Character.getType(first)
    return first.isLetter() ||
        category == Character.NON_SPACING_MARK.toInt() ||
        category == Character.COMBINING_SPACING_MARK.toInt() ||
        category == Character.ENCLOSING_MARK.toInt() ||
        first == '\'' || first == '’'
}

internal fun suggestionReplacementPlan(
    beforeCursor: String,
    afterCursor: String,
    suggestion: String,
): SuggestionReplacementPlan {
    val prefix = suggestionPrefix(beforeCursor)
    val contextBefore = if (prefix.isEmpty()) beforeCursor else beforeCursor.dropLast(prefix.length)
    val needsLeadingSpace = prefix.isEmpty() && beforeCursor.isNotEmpty() &&
        !beforeCursor.last().isWhitespace() && beforeCursor.last() !in "([{\""
    val needsTrailingSpace = afterCursor.firstOrNull()?.isWhitespace() != true
    val committed = buildString {
        if (needsLeadingSpace) append(' ')
        append(suggestion)
        if (needsTrailingSpace) append(' ')
    }
    return SuggestionReplacementPlan(prefix, contextBefore, committed)
}

internal const val MAX_SUGGESTION_CONTEXT_LENGTH = 1_048_576
