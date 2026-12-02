package com.yaman.keyboard.ime

/** Sentence-start capitalization for languages whose written script distinguishes letter case. */
internal object AutoCapitalizationPolicy {
    private val sentenceTerminators = setOf('.', '!', '?', '…', '．', '！', '？')
    private const val closingPunctuation = "\"'”’»›)]}"

    fun shouldCapitalize(
        language: Lang,
        textBeforeCursor: String?,
        editorCapsRequested: Boolean = false,
    ): Boolean {
        if (language.suggestionScript != Character.UnicodeScript.LATIN) return false
        if (editorCapsRequested) return true
        val before = textBeforeCursor ?: return false
        if (before.isBlank()) return true

        val lastLineBreak = maxOf(
            before.lastIndexOf('\n'),
            before.lastIndexOf('\r'),
            before.lastIndexOf('\u2028'),
            before.lastIndexOf('\u2029'),
        )
        val currentLine = before.substring(lastLineBreak + 1)
        val afterNewline = lastLineBreak >= 0 && currentLine.isBlank()
        val trailingPunctuation = punctuationBeforeClosingCharacters(currentLine)
        val afterComma = trailingPunctuation == ','
        val afterSentenceTerminator = trailingPunctuation?.let { it in sentenceTerminators } == true
        return afterNewline || afterComma || afterSentenceTerminator
    }

    private fun punctuationBeforeClosingCharacters(text: String): Char? {
        val line = text.trimEnd()
        var index = line.lastIndex
        while (index >= 0 && line[index] in closingPunctuation) index--
        return line.getOrNull(index)
    }
}
