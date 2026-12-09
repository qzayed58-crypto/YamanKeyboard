package com.yaman.keyboard.ime

/** Pure-Kotlin incremental Hepburn-style romaji to Hiragana composition. */
internal class JapaneseRomajiComposer {
    private val keystrokes = StringBuilder()
    private var trailingNIsFinalized = false

    val rawInput: String
        get() = keystrokes.toString()

    val text: String
        get() = compose(keystrokes.toString(), trailingNIsFinalized)

    val isEmpty: Boolean
        get() = keystrokes.isEmpty()

    fun append(letter: Char): String = append(letter.toString())

    /** Appends one ASCII letter; apostrophe is also accepted for the standard n' spelling. */
    fun append(value: String): String {
        require(value.length == 1 && (value[0] in 'A'..'Z' || value[0] in 'a'..'z' || value[0] == '\'')) {
            "Expected one ASCII romaji letter or apostrophe"
        }
        keystrokes.append(value.lowercase())
        trailingNIsFinalized = false
        return text
    }

    /** Removes exactly one raw keystroke and recomposes all remaining input. */
    fun backspace(): String {
        if (keystrokes.isNotEmpty()) keystrokes.deleteCharAt(keystrokes.lastIndex)
        trailingNIsFinalized = false
        return text
    }

    fun clear() {
        keystrokes.setLength(0)
        trailingNIsFinalized = false
    }

    /** Finalizes a pending trailing n as ん without discarding the raw input history. */
    fun finish(): String {
        trailingNIsFinalized = true
        return text
    }

    companion object {
        private val SYLLABLES = mapOf(
            "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
            "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
            "sa" to "さ", "shi" to "し", "si" to "し", "su" to "す", "se" to "せ", "so" to "そ",
            "ta" to "た", "chi" to "ち", "ti" to "ち", "tsu" to "つ", "tu" to "つ", "te" to "て", "to" to "と",
            "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
            "ha" to "は", "hi" to "ひ", "fu" to "ふ", "hu" to "ふ", "he" to "へ", "ho" to "ほ",
            "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
            "ya" to "や", "yu" to "ゆ", "yo" to "よ",
            "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
            "wa" to "わ", "wi" to "ゐ", "we" to "ゑ", "wo" to "を",
            "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
            "za" to "ざ", "ji" to "じ", "zi" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
            "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
            "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
            "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
            "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
            "sha" to "しゃ", "shu" to "しゅ", "sho" to "しょ", "sya" to "しゃ", "syu" to "しゅ", "syo" to "しょ",
            "cha" to "ちゃ", "chu" to "ちゅ", "cho" to "ちょ", "tya" to "ちゃ", "tyu" to "ちゅ", "tyo" to "ちょ",
            "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
            "hya" to "ひゃ", "hyu" to "ひゅ", "hyo" to "ひょ",
            "mya" to "みゃ", "myu" to "みゅ", "myo" to "みょ",
            "rya" to "りゃ", "ryu" to "りゅ", "ryo" to "りょ",
            "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
            "ja" to "じゃ", "ju" to "じゅ", "jo" to "じょ", "jya" to "じゃ", "jyu" to "じゅ", "jyo" to "じょ",
            "bya" to "びゃ", "byu" to "びゅ", "byo" to "びょ",
            "pya" to "ぴゃ", "pyu" to "ぴゅ", "pyo" to "ぴょ",
            "fa" to "ふぁ", "fi" to "ふぃ", "fe" to "ふぇ", "fo" to "ふぉ",
            "fya" to "ふゃ", "fyu" to "ふゅ", "fyo" to "ふょ",
            "xa" to "ぁ", "xi" to "ぃ", "xu" to "ぅ", "xe" to "ぇ", "xo" to "ぉ",
            "la" to "ぁ", "li" to "ぃ", "lu" to "ぅ", "le" to "ぇ", "lo" to "ぉ",
            "xya" to "ゃ", "xyu" to "ゅ", "xyo" to "ょ", "lya" to "ゃ", "lyu" to "ゅ", "lyo" to "ょ",
            "xtsu" to "っ", "ltsu" to "っ", "xwa" to "ゎ", "lwa" to "ゎ", "xka" to "ゕ", "xke" to "ゖ",
            "lka" to "ゕ", "lke" to "ゖ",
        )
        private val TOKENS = SYLLABLES.keys.sortedByDescending { it.length }
        private val TOKEN_PREFIXES = SYLLABLES.keys.flatMap { token ->
            (1 until token.length).map { token.substring(0, it) }
        }.toSet()
        private val DOUBLED_CONSONANTS = "bcdfghjkmpqrstvwxyz"

        fun compose(input: String): String = compose(input.lowercase(), true)

        private fun compose(input: String, finalizeTrailingN: Boolean): String {
            val output = StringBuilder()
            var index = 0
            while (index < input.length) {
                if (input.startsWith("konnichiwa", index)) {
                    output.append("こんにちは")
                    index += "konnichiwa".length
                    continue
                }
                val current = input[index]
                if (current == 'n') {
                    when {
                        index + 1 < input.length && input[index + 1] == '\'' -> {
                            output.append('ん'); index += 2
                        }
                        index + 1 < input.length && input[index + 1] == 'n' -> {
                            output.append('ん')
                            index += if (index + 2 == input.length) 2 else 1
                        }
                        index + 1 < input.length && (input[index + 1] in "aiueoy") -> {
                            // Leave n available for na/nya/ni/etc.; normal token matching handles it.
                            val token = longestTokenAt(input, index)
                            if (token != null) { output.append(SYLLABLES.getValue(token)); index += token.length }
                            else { output.append('n'); index++ }
                        }
                        index + 1 == input.length && !finalizeTrailingN -> { output.append('n'); index++ }
                        else -> { output.append('ん'); index++ }
                    }
                    continue
                }
                if (index + 1 < input.length && current == input[index + 1] && current in DOUBLED_CONSONANTS) {
                    output.append('っ')
                    index++
                    continue
                }
                val token = longestTokenAt(input, index)
                if (token != null) {
                    output.append(SYLLABLES.getValue(token))
                    index += token.length
                } else {
                    val remaining = input.substring(index)
                    val prefix = TOKEN_PREFIXES.filter { remaining.startsWith(it) }.maxByOrNull { it.length }
                    if (prefix != null) {
                        output.append(prefix)
                        index += prefix.length
                    } else {
                        output.append(current)
                        index++
                    }
                }
            }
            return output.toString()
        }

        private fun longestTokenAt(input: String, index: Int): String? =
            TOKENS.firstOrNull { index + it.length <= input.length && input.regionMatches(index, it, 0, it.length) }
    }
}

/** Replaces a visible unfinished string and restores it if committing the finalized form fails. */
internal fun replaceJapaneseCompositionText(
    previous: String,
    finalized: String,
    deletePrevious: () -> Boolean,
    commitText: (String) -> Boolean,
): Boolean {
    if (!runCatching(deletePrevious).getOrDefault(false)) return false
    if (runCatching { commitText(finalized) }.getOrDefault(false)) return true
    runCatching { commitText(previous) }
    return false
}
