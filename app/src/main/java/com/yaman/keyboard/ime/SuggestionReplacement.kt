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

internal data class SuggestionTextReplacement(val text: String, val cursor: Int)

internal fun replaceSuggestionWordInText(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    suggestion: String,
): SuggestionTextReplacement {
    var start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    var end = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    if (start == end) {
        var wordStart = start
        var wordEnd = start
        while (wordStart > 0 && isSuggestionWordCharacter(text[wordStart - 1])) wordStart--
        while (wordEnd < text.length && isSuggestionWordCharacter(text[wordEnd])) wordEnd++
        if (wordStart != wordEnd) {
            start = wordStart
            end = wordEnd
        }
    }
    val replaced = text.substring(0, start) + suggestion + text.substring(end)
    return SuggestionTextReplacement(replaced, start + suggestion.length)
}

private fun isSuggestionWordCharacter(char: Char): Boolean {
    val category = Character.getType(char)
    return char.isLetter() ||
        category == Character.NON_SPACING_MARK.toInt() ||
        category == Character.COMBINING_SPACING_MARK.toInt() ||
        category == Character.ENCLOSING_MARK.toInt() ||
        char == '\'' || char == '’'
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
