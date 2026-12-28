package com.yaman.keyboard.ime

private val SUGGESTION_PREFIX_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*$")
private val HYPHENATED_SUGGESTION_PREFIX_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’‐‑-]*$")

internal data class SuggestionReplacementPlan(
    val prefix: String,
    val contextBefore: String,
    val textToCommit: String,
) {
    val prefixLength: Int get() = prefix.length
}

internal fun suggestionPrefix(beforeCursor: String, language: Lang = Lang.EN): String = when (language) {
    Lang.ZH -> chinesePinyinComposition(beforeCursor)
    Lang.ID -> languageWordRegex(language).findAll(beforeCursor).lastOrNull()
        ?.takeIf { it.range.last == beforeCursor.lastIndex }?.value.orEmpty()
    Lang.FR, Lang.ES -> HYPHENATED_SUGGESTION_PREFIX_REGEX.find(beforeCursor)?.value.orEmpty()
    else -> SUGGESTION_PREFIX_REGEX.find(beforeCursor)?.value.orEmpty()
}

internal fun suggestionContextMayContinueWord(text: String, language: Lang = Lang.EN): Boolean {
    val first = text.firstOrNull() ?: return false
    val category = Character.getType(first)
    return first.isLetter() ||
        category == Character.NON_SPACING_MARK.toInt() ||
        category == Character.COMBINING_SPACING_MARK.toInt() ||
        category == Character.ENCLOSING_MARK.toInt() ||
        first == '\'' || first == '’' ||
        (first in "‐‑-" && (language == Lang.ID || language == Lang.FR || language == Lang.ES))
}

internal data class SuggestionTextReplacement(
    val text: String,
    val cursor: Int,
    val replaceStart: Int = 0,
    val replaceEnd: Int = 0,
    val insertedText: String = "",
)

internal fun googleSearchSuggestionRange(
    textLength: Int,
    selectionStart: Int,
    selectionEnd: Int,
    composingStart: Int = -1,
    composingEnd: Int = -1,
): Pair<Int, Int> {
    val start = selectionStart.takeIf { it in 0..textLength } ?: textLength
    val end = selectionEnd.takeIf { it in 0..textLength } ?: start
    if (start == end && composingStart in 0..textLength && composingEnd in 0..textLength && composingEnd > composingStart) {
        return composingStart to composingEnd
    }
    return start to end
}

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
    return SuggestionTextReplacement(replaced, start + suggestion.length, start, end, suggestion)
}

internal fun replaceGoogleSearchSuggestionAtCursor(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    suggestion: String,
): SuggestionTextReplacement {
    val chosen = suggestion.trim()
    if (chosen.isEmpty()) {
        val cursor = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        return SuggestionTextReplacement(text, cursor)
    }
    val replacement = replaceSuggestionWordInText(text, selectionStart, selectionEnd, chosen)
    val hasFollowingSpace = replacement.text.getOrNull(replacement.cursor)?.isWhitespace() == true
    val inserted = chosen + if (hasFollowingSpace) "" else " "
    val updated = if (hasFollowingSpace) replacement.text else {
        replacement.text.substring(0, replacement.cursor) + " " + replacement.text.substring(replacement.cursor)
    }
    return SuggestionTextReplacement(
        text = updated,
        cursor = replacement.cursor + 1,
        replaceStart = replacement.replaceStart,
        replaceEnd = replacement.replaceEnd,
        insertedText = inserted,
    )
}

internal fun replaceAiSuggestionAtCursor(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    suggestion: String,
): SuggestionTextReplacement {
    val chosen = suggestion.trim()
    if (chosen.isEmpty()) return SuggestionTextReplacement(text, maxOf(selectionStart, selectionEnd).coerceIn(0, text.length))
    val replacement = replaceSuggestionWordInText(text, selectionStart, selectionEnd, chosen)
    val followingText = replacement.text.substring(replacement.cursor)
    val needsSpace = followingText.firstOrNull() != ' '
    val updatedText = if (needsSpace) {
        replacement.text.substring(0, replacement.cursor) + " " + followingText
    } else {
        replacement.text
    }
    return SuggestionTextReplacement(updatedText, replacement.cursor + 1)
}

private fun isSuggestionWordCharacter(char: Char): Boolean {
    val category = Character.getType(char)
    return char.isLetter() ||
        category == Character.NON_SPACING_MARK.toInt() ||
        category == Character.COMBINING_SPACING_MARK.toInt() ||
        category == Character.ENCLOSING_MARK.toInt() ||
        char == '\'' || char == '’' || char in "‐‑-"
}

internal fun suggestionReplacementPlan(
    beforeCursor: String,
    afterCursor: String,
    suggestion: String,
    language: Lang = Lang.EN,
    japaneseQuery: JapaneseSuggestionQuery? = null,
): SuggestionReplacementPlan {
    val prefix = suggestionPrefix(beforeCursor, language)
    val contextBefore = if (prefix.isEmpty()) beforeCursor else beforeCursor.dropLast(prefix.length)
    if (language == Lang.JA && japaneseQuery != null) {
        return SuggestionReplacementPlan(japaneseQuery.prefix, japaneseQuery.contextBefore, suggestion)
    }
    if (language == Lang.ZH || language == Lang.JA) {
        return SuggestionReplacementPlan(prefix, contextBefore, suggestion)
    }
    val needsLeadingSpace = prefix.isEmpty() && beforeCursor.isNotEmpty() &&
        !beforeCursor.last().isWhitespace() && beforeCursor.last() !in "([{\""
    // متطلب ثابت من المستخدم — لا يحذفه أي عميل ولا يعطّله: مسافة بعد كل كلمة
    // تُختار من الاقتراحات. لا تُضاف فقط إن كانت بعد المؤشر مسافة أصلاً.
    // يحرسه AutoSpaceAfterSuggestionTest.
    val needsTrailingSpace = afterCursor.firstOrNull() != ' '
    val committed = buildString {
        if (needsLeadingSpace) append(' ')
        append(suggestion)
        if (needsTrailingSpace) append(' ')
    }
    return SuggestionReplacementPlan(prefix, contextBefore, committed)
}

/**
 * المسافة التلقائية بعد الاقتراح تُفصل عن نص الإدراج لتُدرج وحدها
 * بعد الكلمة: إدراجها داخل نص استبدال منطقة التأليف نفسه يجعل بعض
 * المحررات تبتلعها فلا تظهر مسافة بعد الاقتراح المختار. الإدراج
 * المستقل بعد إتمام الكلمة يضعها كما تضعها ضغطة المسافة نفسها.
 * يعيد النص بلا المسافة الأخيرة، وهل كانت فيه مسافة أخيرة تُدرج.
 *
 * متطلب ثابت من المستخدم: لا يحذف أي عميل هذه المسافة.
 */
internal fun splitSuggestionTrailingSpace(textToCommit: String): Pair<String, Boolean> =
    if (textToCommit.length > 1 && textToCommit.endsWith(' ')) {
        textToCommit.dropLast(1) to true
    } else {
        textToCommit to false
    }

internal fun chineseContinuationReplacementPlan(
    beforeCursor: String,
    firstCharacter: String,
    suggestion: String,
): SuggestionReplacementPlan? {
    if (!isSingleHanCharacter(firstCharacter) || !beforeCursor.endsWith(firstCharacter) ||
        !suggestion.startsWith(firstCharacter) || suggestion.codePointCount(0, suggestion.length) < 2
    ) return null
    return SuggestionReplacementPlan(
        prefix = firstCharacter,
        contextBefore = beforeCursor.dropLast(firstCharacter.length),
        textToCommit = suggestion,
    )
}

internal const val MAX_SUGGESTION_CONTEXT_LENGTH = 1_048_576
