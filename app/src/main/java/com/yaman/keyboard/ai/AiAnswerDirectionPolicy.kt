package com.yaman.keyboard.ai

/** Uses the answer's first strong letter, not the prompt or keyboard language, to choose text direction. */
internal object AiAnswerDirectionPolicy {
    fun isArabic(text: String, fallback: Boolean): Boolean {
        var offset = 0
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            val script = Character.UnicodeScript.of(codePoint)
            if (script == Character.UnicodeScript.ARABIC) return true
            if (Character.isLetter(codePoint)) return false
            offset += Character.charCount(codePoint)
        }
        return fallback
    }
}
