package com.yaman.keyboard.ime

/** Deterministic, offline transliteration for the kana spellings accepted by the IME. */
internal object JapaneseRomajiTransliterator {
    private val syllables = mapOf(
        "あ" to "a", "い" to "i", "う" to "u", "え" to "e", "お" to "o",
        "か" to "ka", "き" to "ki", "く" to "ku", "け" to "ke", "こ" to "ko",
        "さ" to "sa", "し" to "shi", "す" to "su", "せ" to "se", "そ" to "so",
        "た" to "ta", "ち" to "chi", "つ" to "tsu", "て" to "te", "と" to "to",
        "な" to "na", "に" to "ni", "ぬ" to "nu", "ね" to "ne", "の" to "no",
        "は" to "ha", "ひ" to "hi", "ふ" to "fu", "へ" to "he", "ほ" to "ho",
        "ま" to "ma", "み" to "mi", "む" to "mu", "め" to "me", "も" to "mo",
        "や" to "ya", "ゆ" to "yu", "よ" to "yo",
        "ら" to "ra", "り" to "ri", "る" to "ru", "れ" to "re", "ろ" to "ro",
        "わ" to "wa", "ゐ" to "wi", "ゑ" to "we", "を" to "wo",
        "が" to "ga", "ぎ" to "gi", "ぐ" to "gu", "げ" to "ge", "ご" to "go",
        "ざ" to "za", "じ" to "ji", "ず" to "zu", "ぜ" to "ze", "ぞ" to "zo",
        "だ" to "da", "ぢ" to "di", "づ" to "du", "で" to "de", "ど" to "do",
        "ば" to "ba", "び" to "bi", "ぶ" to "bu", "べ" to "be", "ぼ" to "bo",
        "ぱ" to "pa", "ぴ" to "pi", "ぷ" to "pu", "ぺ" to "pe", "ぽ" to "po",
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",
        "ふぁ" to "fa", "ふぃ" to "fi", "ふぇ" to "fe", "ふぉ" to "fo",
        "ふゃ" to "fya", "ふゅ" to "fyu", "ふょ" to "fyo",
        "いぇ" to "ye", "うぃ" to "wi", "うぇ" to "we", "うぉ" to "wo",
        "てぃ" to "thi", "でぃ" to "dhi", "とぅ" to "twu", "どぅ" to "dwu",
        "ゔ" to "vu", "ゔぁ" to "va", "ゔぃ" to "vi", "ゔぇ" to "ve", "ゔぉ" to "vo",
        "ぁ" to "xa", "ぃ" to "xi", "ぅ" to "xu", "ぇ" to "xe", "ぉ" to "xo",
        "ゃ" to "xya", "ゅ" to "xyu", "ょ" to "xyo", "ゎ" to "xwa",
        "ゕ" to "xka", "ゖ" to "xke",
    )
    private val tokens = syllables.keys.sortedByDescending(String::length)
    private val voicedInitials = mapOf('k' to 'g', 's' to 'z', 't' to 'd', 'h' to 'b')
    private val romajiQueryPattern = Regex("[a-z']+")

    fun normalizeQuery(raw: String): String? = raw.trim().lowercase().takeIf(romajiQueryPattern::matches)

    fun romanize(rawReading: String): String {
        val reading = JapaneseScriptPolicy.normalizeReading(rawReading)
        val out = StringBuilder(reading.length * 2)
        var lastSyllable: String? = null
        var index = 0
        while (index < reading.length) {
            when (reading[index]) {
                'ん' -> {
                    val next = tokenAt(reading, index + 1)?.second
                    val nextInitial = next?.firstOrNull()
                    out.append(if (nextInitial != null && nextInitial in "aiueoy") "n'" else "n")
                    lastSyllable = "n"
                    index++
                }
                'っ' -> {
                    val next = tokenAt(reading, index + 1)?.second
                    val initial = next?.firstOrNull()
                    if (initial != null && initial in "bcdfghjklmpqrstvwxyz") out.append(initial)
                    else out.append("xtsu")
                    lastSyllable = "っ"
                    index++
                }
                'ー' -> {
                    val previousVowel = out.lastOrNull { it in "aeiou" }
                    if (previousVowel != null) out.append(previousVowel)
                    index++
                }
                'ゝ', 'ゞ' -> {
                    val previous = lastSyllable
                    val repeated = if (reading[index] == 'ゞ' && previous != null) {
                        previous.replaceFirstChar { voicedInitials[it] ?: it }
                    } else previous
                    out.append(repeated ?: "x")
                    lastSyllable = repeated
                    index++
                }
                else -> {
                    val token = tokenAt(reading, index)
                    if (token == null) {
                        out.append('x')
                        lastSyllable = "x"
                        index++
                    } else {
                        out.append(token.second)
                        lastSyllable = token.second
                        index += token.first.length
                    }
                }
            }
        }
        return out.toString()
    }

    private fun tokenAt(text: String, start: Int): Pair<String, String>? {
        if (start !in text.indices) return null
        return tokens.firstNotNullOfOrNull { token ->
            if (text.startsWith(token, start)) token to syllables.getValue(token) else null
        }
    }
}
