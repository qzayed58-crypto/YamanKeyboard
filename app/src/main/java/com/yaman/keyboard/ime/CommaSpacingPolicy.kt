package com.yaman.keyboard.ime

/** Language-agnostic spacing for comma keys and their typographic variants. */
internal object CommaSpacingPolicy {
    private val commaCharacters = setOf(',', '،', '，', '、')

    fun shouldInsertTrailingSpace(
        insertedText: String,
        textAfterCursor: CharSequence?,
    ): Boolean {
        if (insertedText.length != 1 || insertedText[0] !in commaCharacters) return false
        return textAfterCursor?.firstOrNull()?.isWhitespace() != true
    }
}
