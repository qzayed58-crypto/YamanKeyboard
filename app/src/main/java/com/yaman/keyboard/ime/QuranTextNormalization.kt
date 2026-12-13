package com.yaman.keyboard.ime

/**
 * Normalizes only the written form of the divine name in loaded Quran text.
 * The Tanzil source asset remains untouched; the second lam keeps shadda and
 * fatha without dagger alif, each haa's Quranic vowel and all other text remain.
 */
internal object QuranTextNormalization {
    private const val ALEF_WASLA = '\u0671'
    private const val ALEF = '\u0627'
    private const val LAM = '\u0644'
    private const val HAA = '\u0647'
    private const val SHADDA = '\u0651'
    private const val FATHA = '\u064e'
    private const val DAGGER_ALIF = '\u0670'
    private const val MADDAH_ABOVE = '\u0653'

    private val wordPattern = Regex("\\S+")
    private val fullNamePrefixes = setOf("", "ء", "أب", "ب", "ت", "ف", "و", "وت")
    private val contractedNamePrefixes = setOf("", "ف", "و")

    fun normalizeDivineName(text: String): String = wordPattern.replace(text) { match ->
        normalizeToken(match.value)
    }

    fun addMaddMarks(text: String, letterIndices: List<Int>): String {
        if (letterIndices.isEmpty()) return text
        val letterCount = text.count { Character.isLetter(it) }
        require(letterIndices.all { it in 0 until letterCount }) { "Madd position is outside Quran text" }
        val requestedCounts = letterIndices.groupingBy { it }.eachCount()
        return buildString(text.length + letterIndices.size) {
            var index = 0
            var letterIndex = -1
            while (index < text.length) {
                val character = text[index]
                append(character)
                if (!Character.isLetter(character)) {
                    index++
                    continue
                }
                letterIndex++
                index++
                var existingMaddCount = 0
                while (index < text.length && isCombiningMark(text[index])) {
                    if (text[index] == MADDAH_ABOVE) existingMaddCount++
                    append(text[index])
                    index++
                }
                repeat(((requestedCounts[letterIndex] ?: 0) - existingMaddCount).coerceAtLeast(0)) {
                    append(MADDAH_ABOVE)
                }
            }
        }
    }

    private fun normalizeToken(token: String): String {
        val baseIndices = mutableListOf<Int>()
        val baseLetters = StringBuilder(token.length)
        token.forEachIndexed { index, character ->
            if (!isCombiningMark(character)) {
                baseIndices += index
                baseLetters.append(if (character == ALEF_WASLA) ALEF else character)
            }
        }

        val letters = baseLetters.toString()
        val nameStart = when {
            letters.endsWith("الله") && letters.dropLast(4) in fullNamePrefixes -> letters.length - 4
            letters.endsWith("لله") && letters.dropLast(3) in contractedNamePrefixes -> letters.length - 3
            else -> return token
        }
        val lamIndex = baseIndices[letters.length - 2]
        val haaIndex = baseIndices[letters.length - 1]
        val alifIndex = if (letters.endsWith("الله")) baseIndices[nameStart] else null
        val lamMarksEnd = marksEnd(token, lamIndex)
        val haaMarksEnd = marksEnd(token, haaIndex)
        val lamMarks = token.substring(lamIndex + 1, lamMarksEnd)
        val haaMarks = token.substring(haaIndex + 1, haaMarksEnd)
        val normalizedLamMarks = buildString(lamMarks.length + 2) {
            append(SHADDA)
            append(FATHA)
            lamMarks.filterNotTo(this) { it == SHADDA || it == FATHA || it == DAGGER_ALIF }
        }
        val normalizedHaaMarks = haaMarks.filterNot { it == SHADDA }
        val changeAlif = alifIndex != null && token[alifIndex] == ALEF_WASLA

        if (!changeAlif && lamMarks == normalizedLamMarks && haaMarks == normalizedHaaMarks) {
            return token
        }

        return buildString(token.length + 2) {
            var index = 0
            while (index < token.length) {
                when (index) {
                    alifIndex -> {
                        append(ALEF)
                        index++
                    }
                    lamIndex -> {
                        append(token[index])
                        append(normalizedLamMarks)
                        index = lamMarksEnd
                    }
                    haaIndex -> {
                        append(token[index])
                        append(normalizedHaaMarks)
                        index = haaMarksEnd
                    }
                    else -> {
                        append(token[index])
                        index++
                    }
                }
            }
        }
    }

    private fun marksEnd(value: String, baseIndex: Int): Int {
        var end = baseIndex + 1
        while (end < value.length && isCombiningMark(value[end])) end++
        return end
    }

    private fun isCombiningMark(value: Char): Boolean = when (Character.getType(value)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
        -> true
        else -> false
    }
}
