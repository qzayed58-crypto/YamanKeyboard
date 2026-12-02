package com.yaman.keyboard.ime

/** Sentence-start capitalization for languages whose written script distinguishes letter case. */
internal object AutoCapitalizationPolicy {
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
        val afterComma = currentLine.trimEnd().endsWith(',')
        return afterNewline || afterComma
    }
}
