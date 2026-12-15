package com.yaman.keyboard.ime

import android.text.InputType

/** True for password, email, or URL editor types; callers must not learn or suggest text there. */
fun isSensitiveInputType(inputType: Int): Boolean {
    val inputClass = inputType and InputType.TYPE_MASK_CLASS
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return (inputClass == InputType.TYPE_CLASS_TEXT && variation in setOf(
        InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_URI,
    )) || (inputClass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
}

/** Local learning also stores only plain letter tokens; digits and punctuation are rejected. */
fun isPlainLearningText(text: String, language: Lang): Boolean {
    if (text.isBlank()) return false
    if (language == Lang.JA) return text.split(Regex("\\s+")).all(JapaneseScriptPolicy::isJapaneseWord)
    if (language == Lang.ZH) return text.split(Regex("\\s+")).all { token ->
        if (token.isEmpty()) return@all false
        var offset = 0
        while (offset < token.length) {
            val codePoint = token.codePointAt(offset)
            if (!isHanCodePoint(codePoint)) return@all false
            offset += Character.charCount(codePoint)
        }
        true
    }
    // Arabic: every Arabic letter form (آ أ إ ؤ ئ ة ى ٱ ...) plus diacritics
    // (tashkeel) and internal tatweel. A token mixing in digits, symbols or
    // another script never matches, so it is never learned. The exact
    // written form, diacritics included, is what gets stored and suggested.
    val tokenPattern = when (language) {
        Lang.EN -> Regex("[A-Za-z]+")
        Lang.ID -> INDONESIAN_WORD_REGEX
        Lang.AR -> Regex("[\\u0621-\\u063A\\u0641-\\u064A\\u066E-\\u06D3\\u06FA-\\u06FC\\u0750-\\u077F\\u08A0-\\u08FF][\\u0621-\\u063A\\u0640-\\u064A\\u066E-\\u06D3\\u06FA-\\u06FC\\u0750-\\u077F\\u08A0-\\u08FF\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]*")
        else -> languageWordRegex(language)
    }
    return text.split(Regex("\\s+")).all { token ->
        tokenPattern.matches(token) && isSuggestionLanguageText(token, language)
    }
}
