package com.yaman.keyboard.ime

/**
 * The "30% rule" for Arabic suggestions: a word the user has never used is suggested
 * only once the typed letters cover at least 30% of the word's letters.
 *
 * Counting: tashkeel and tatweel are ignored; a leading plain definite article
 * (ال, also after the و/ب operators) is not counted. The check runs on the literal
 * text before hamza/alif-maqsura folding so words such as إلى and إلا count normally.
 */
internal object ArabicPrefixCoveragePolicy {
    private val operators = arrayOf("وبال", "وال", "بال", "ال")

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
        var clean = stripMarks(text)
        for (operator in operators) {
            if (clean.startsWith(operator)) {
                clean = clean.drop(operator.length)
                // Keep the operator's و/ب out of the count too.
                break
            }
        }
        return clean.codePointCount(0, clean.length)
    }

    fun covers(typed: String, word: String): Boolean {
        val wordLength = countedLength(word)
        if (wordLength == 0) return true
        return wordLength * 3 <= 10 * countedLength(typed)
    }

    /** Upper bound of identity length worth scanning for [typed] (ال may add 2, plus slack). */
    fun maxIdentityLength(typed: String): Int = (10 * countedLength(typed)) / 3 + 4

    /** أطول كلمة (بالعدّ المعتمد) يجوز البحث عنها: 30% مما كُتب على الأقل. */
    fun maxCountedLength(typed: String): Int = (10 * countedLength(typed)) / 3
}
