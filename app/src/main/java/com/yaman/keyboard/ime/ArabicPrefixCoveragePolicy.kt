package com.yaman.keyboard.ime

/**
 * The "30% rule" for Arabic suggestions: a word the user has never used is suggested
 * only once the typed letters cover at least 30% of the word's letters. Every typed
 * letter counts, including a leading ال (ال is two of the six letters of الكتاب, so it
 * already passes; المدرسة needs one more letter). Example: ك is one of the three
 * letters of كيف (33%), so كيف is suggested, while كتاب (25%) is not yet.
 *
 * Counting: tashkeel and tatweel are ignored. The check runs on the literal text
 * before hamza/alif-maqsura folding so words such as إلى and إلا count normally.
 * Words the user has actually used are exempt; callers enforce that exemption.
 */
internal object ArabicPrefixCoveragePolicy {
    private fun stripMarks(text: String): String = buildString(text.length) {
        for (char in text.trim()) {
            if (char == 'ـ') continue
            val type = Character.getType(char.code)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
            ) continue
            append(char)
        }
    }

    fun countedLength(text: String): Int {
        val clean = stripMarks(text)
        return clean.codePointCount(0, clean.length)
    }

    fun covers(typed: String, word: String): Boolean {
        val wordLength = countedLength(word)
        if (wordLength == 0) return true
        // typed / word >= 30%, in integers: typed * 10 >= word * 3.
        return countedLength(typed) * 10 >= wordLength * 3
    }

    /** Upper bound of identity length worth scanning for [typed] (plus folding slack). */
    fun maxIdentityLength(typed: String): Int = countedLength(typed) * 10 / 3 + 2
}
