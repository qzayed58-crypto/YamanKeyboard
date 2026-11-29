package com.yaman.keyboard.ime

/** Deterministic 2-beolsik Hangul composition, kept pure Kotlin for fast unit tests. */
internal class KoreanHangulComposer {
    private val keystrokes = StringBuilder()

    val text: String get() = compose(keystrokes.toString())
    val isEmpty: Boolean get() = keystrokes.isEmpty()

    fun append(jamo: String): String {
        require(jamo.length == 1 && jamo[0] in ALL_JAMO) { "Expected one Korean compatibility jamo" }
        keystrokes.append(jamo)
        return text
    }

    fun backspace(): String {
        if (keystrokes.isNotEmpty()) keystrokes.deleteCharAt(keystrokes.lastIndex)
        return text
    }

    fun clear() {
        keystrokes.setLength(0)
    }

    companion object {
        private const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        private const val VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅛㅜㅠㅡㅣ"
        private val FINAL_CONSONANTS = listOf(
            "", "ㄱ", "ㄲ", "ㄳ", "ㄴ", "ㄵ", "ㄶ", "ㄷ", "ㄹ", "ㄺ", "ㄻ", "ㄼ", "ㄽ", "ㄾ", "ㄿ", "ㅀ",
            "ㅁ", "ㅂ", "ㅄ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ",
        )
        private val INITIAL_INDEX = INITIALS.mapIndexed { index, value -> value.toString() to index }.toMap()
        private val VOWEL_INDEX = listOf(
            "ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅘ", "ㅙ", "ㅚ", "ㅛ", "ㅜ", "ㅝ", "ㅞ",
            "ㅟ", "ㅠ", "ㅡ", "ㅢ", "ㅣ",
        ).mapIndexed { index, value -> value to index }.toMap()
        private val FINAL_INDEX = FINAL_CONSONANTS.mapIndexed { index, value -> value to index }.toMap()
        private val SIMPLE_FINAL = mapOf(
            "ㄱ" to "ㄱ", "ㄲ" to "ㄲ", "ㄴ" to "ㄴ", "ㄷ" to "ㄷ", "ㄹ" to "ㄹ", "ㅁ" to "ㅁ", "ㅂ" to "ㅂ",
            "ㅅ" to "ㅅ", "ㅆ" to "ㅆ", "ㅇ" to "ㅇ", "ㅈ" to "ㅈ", "ㅊ" to "ㅊ", "ㅋ" to "ㅋ", "ㅌ" to "ㅌ",
            "ㅍ" to "ㅍ", "ㅎ" to "ㅎ",
        )
        private val COMPOUND_FINALS = mapOf(
            "ㄱㄱ" to "ㄲ", "ㄱㅅ" to "ㄳ", "ㄴㅈ" to "ㄵ", "ㄴㅎ" to "ㄶ", "ㄹㄱ" to "ㄺ", "ㄹㅁ" to "ㄻ",
            "ㄹㅂ" to "ㄼ", "ㄹㅅ" to "ㄽ", "ㄹㅌ" to "ㄾ", "ㄹㅍ" to "ㄿ", "ㄹㅎ" to "ㅀ", "ㅂㅅ" to "ㅄ",
            "ㅅㅅ" to "ㅆ",
        )
        private val FINAL_SPLIT = mapOf(
            "ㄳ" to ("ㄱ" to "ㅅ"), "ㄵ" to ("ㄴ" to "ㅈ"), "ㄶ" to ("ㄴ" to "ㅎ"),
            "ㄺ" to ("ㄹ" to "ㄱ"), "ㄻ" to ("ㄹ" to "ㅁ"), "ㄼ" to ("ㄹ" to "ㅂ"),
            "ㄽ" to ("ㄹ" to "ㅅ"), "ㄾ" to ("ㄹ" to "ㅌ"), "ㄿ" to ("ㄹ" to "ㅍ"),
            "ㅀ" to ("ㄹ" to "ㅎ"), "ㅄ" to ("ㅂ" to "ㅅ"),
        )
        private val COMPOUND_VOWELS = mapOf(
            "ㅗㅏ" to "ㅘ", "ㅗㅐ" to "ㅙ", "ㅗㅣ" to "ㅚ", "ㅘㅣ" to "ㅙ", "ㅜㅓ" to "ㅝ", "ㅜㅔ" to "ㅞ",
            "ㅜㅣ" to "ㅟ", "ㅡㅣ" to "ㅢ",
        )
        private val SHIFTED_JAMO = mapOf("ㅂ" to "ㅃ", "ㅈ" to "ㅉ", "ㄷ" to "ㄸ", "ㄱ" to "ㄲ", "ㅅ" to "ㅆ", "ㅐ" to "ㅒ", "ㅔ" to "ㅖ")
        private val ALL_JAMO = (INITIALS + "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ").toSet()

        fun shiftedKey(base: String): String? = SHIFTED_JAMO[base]

        fun isInputJamo(value: String): Boolean = value.length == 1 && value[0] in ALL_JAMO

        fun compose(input: String): String {
            val output = StringBuilder()
            var initial: String? = null
            var vowel: String? = null
            var final: String? = null

            fun flush() {
                when {
                    initial != null && vowel != null -> {
                        val l = INITIAL_INDEX.getValue(initial!!)
                        val v = VOWEL_INDEX.getValue(vowel!!)
                        val t = FINAL_INDEX.getValue(final ?: "")
                        output.append((0xAC00 + (l * 21 + v) * 28 + t).toChar())
                    }
                    initial != null -> output.append(initial)
                    vowel != null -> output.append(vowel)
                    final != null -> output.append(final)
                }
                initial = null
                vowel = null
                final = null
            }

            input.forEach { jamo ->
                val value = jamo.toString()
                if (value in VOWEL_INDEX) {
                    when {
                        initial != null && vowel == null -> vowel = value
                        initial != null && vowel != null && final == null -> {
                            val combined = COMPOUND_VOWELS[vowel + value]
                            if (combined != null) vowel = combined else { flush(); vowel = value }
                        }
                        initial != null && vowel != null && final != null -> {
                            val (keptFinal, movedInitial) = FINAL_SPLIT[final!!] ?: ("" to final!!)
                            final = keptFinal.ifEmpty { null }
                            flush()
                            initial = movedInitial
                            vowel = value
                        }
                        initial == null && vowel != null -> {
                            val combined = COMPOUND_VOWELS[vowel + value]
                            if (combined != null) vowel = combined else { flush(); vowel = value }
                        }
                        else -> { flush(); vowel = value }
                    }
                } else {
                    when {
                        initial == null -> {
                            if (vowel != null) flush()
                            initial = value
                        }
                        vowel == null -> { flush(); initial = value }
                        final == null -> {
                            val candidate = SIMPLE_FINAL[value]
                            if (candidate != null) final = candidate else { flush(); initial = value }
                        }
                        else -> {
                            val combined = COMPOUND_FINALS[final!! + value]
                            if (combined != null) final = combined else { flush(); initial = value }
                        }
                    }
                }
            }
            flush()
            return output.toString()
        }
    }
}
