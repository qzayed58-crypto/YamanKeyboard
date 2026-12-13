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
    private const val DAMMA = '\u064f'
    private const val KASRA = '\u0650'

    private val wordPattern = Regex("\\S+")
    private val fullNamePrefixes = setOf("", "ء", "أب", "ب", "ت", "ف", "و", "وت")
    private val contractedNamePrefixes = setOf("", "ف", "و")
    private val insertionHaaVowels = setOf('\u064B', '\u064C', '\u064D', FATHA, DAMMA, KASRA)

    fun normalizeDivineName(text: String): String = wordPattern.replace(text) { match ->
        normalizeToken(match.value)
    }

    fun normalizeDivineNameForInsertion(text: String): String = wordPattern.replace(text) { match ->
        normalizeTokenForInsertion(match.value)
    }

    private fun normalizeTokenForInsertion(token: String): String {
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
        val haaIndex = baseIndices.last()
        val haaMarksEnd = marksEnd(token, haaIndex)
        val haaVowel = token.substring(haaIndex + 1, haaMarksEnd)
            .firstOrNull { it in insertionHaaVowels }
        val alifIndex = if (letters.endsWith("الله")) baseIndices[nameStart] else null

        return buildString(token.length) {
            token.forEachIndexed { index, character ->
                if (!isCombiningMark(character)) {
                    append(if (index == alifIndex && character == ALEF_WASLA) ALEF else character)
                    if (index == haaIndex && haaVowel != null) append(haaVowel)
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
        val normalizedLamMarks = buildString(2) {
            append(SHADDA)
            append(FATHA)
        }
        val normalizedHaaMarks = haaMarks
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
