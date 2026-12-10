package com.yaman.keyboard.ime

/** Language-aware spacing for comma keys and their typographic variants. */
internal object CommaSpacingPolicy {
    private val commaCharacters = setOf(',', '،', '，', '、')

    fun shouldInsertTrailingSpace(
        insertedText: String,
        textAfterCursor: CharSequence?,
        language: Lang = Lang.EN,
    ): Boolean {
        if (insertedText.length != 1 || insertedText[0] !in commaCharacters) return false
        if (language == Lang.JA && insertedText != "," && insertedText != "、") return false
        return textAfterCursor?.firstOrNull()?.isWhitespace() != true
    }
}
