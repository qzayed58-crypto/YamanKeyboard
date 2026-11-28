package com.yaman.keyboard.ime

import java.text.Normalizer
import java.util.Locale

internal data class ChinesePinyinRecord(val word: String, val pinyin: String)

private data class PinyinSyllable(val start: Int, val endExclusive: Int, val tone: Int)
private data class ParsedPinyin(
    val letters: String,
    val tonesAtLetters: Map<Int, Int>,
    val syllables: List<PinyinSyllable>,
) {
    val hasExplicitTone: Boolean get() = tonesAtLetters.isNotEmpty()
}

/** Pinyin matching is tone-insensitive until the user explicitly types a tone mark or number. */
internal class ChinesePinyinIndex(records: List<ChinesePinyinRecord>) {
    private data class Entry(val word: String, val reading: ParsedPinyin, val sourceOrder: Int)

    private val entries: List<Entry> = records.mapIndexedNotNull { index, record ->
        if (!isLearnableSuggestionWord(record.word, Lang.ZH)) return@mapIndexedNotNull null
        val reading = parseReading(record.pinyin) ?: return@mapIndexedNotNull null
        if (reading.letters.isEmpty()) return@mapIndexedNotNull null
        Entry(record.word, reading, index)
    }
    private val byInitial = entries.groupBy { it.reading.letters.take(1) }
    private val byTwoLetters = entries.filter { it.reading.letters.length >= 2 }
        .groupBy { it.reading.letters.take(2) }

    fun suggest(
        input: String,
        maxSuggestions: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
    ): List<String> {
        val query = parsePinyin(input) ?: return emptyList()
        if (query.letters.isEmpty()) return emptyList()
        val limit = maxSuggestions.coerceIn(1, 7)
        val pool = if (query.letters.length == 1) byInitial[query.letters] else byTwoLetters[query.letters.take(2)]
        if (pool.isNullOrEmpty()) return emptyList()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        val seenWords = hashSetOf<String>()
        val matches = pool.asSequence()
            .filter { it.reading.letters.startsWith(query.letters) }
            .filter { toneConstraintsMatch(query, it.reading) }
            .filterNot { suggestionIdentityKey(it.word, Lang.ZH) in suppressed }
            .filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) }
            .filter { seenWords.add(suggestionIdentityKey(it.word, Lang.ZH)) }
            .sortedWith(
                compareByDescending<Entry> { learned[suggestionIdentityKey(it.word, Lang.ZH)] ?: 0 }
                    .thenBy { it.sourceOrder },
            )
            .toList()
        if (matches.isEmpty()) return emptyList()

        val exact = matches.filter { it.reading.letters == query.letters }
        val longer = matches.filter { it.reading.letters.length > query.letters.length }
        val exactSlots = limit
        val exactTop = if (query.hasExplicitTone) exact.take(exactSlots)
        else exactMatchesWithToneVariety(exact, exactSlots)
        val longerTop = interleaveToneSignatures(longer, (limit - exactTop.size).coerceAtLeast(0))
        return (exactTop + longerTop).take(limit).map(Entry::word)
    }

    companion object {
        private val TONE_MARKS = mapOf(
            '\u0304' to 1, // macron
            '\u0301' to 2, // acute
            '\u030c' to 3, // caron
            '\u0300' to 4, // grave
        )

        private fun exactMatchesWithToneVariety(exact: List<Entry>, limit: Int): List<Entry> {
            if (exact.isEmpty() || limit <= 0) return emptyList()
            val oneSyllable = exact.all { it.reading.syllables.size == 1 }
            if (!oneSyllable) return interleaveToneSignatures(exact, limit)

            val byTone = exact.groupBy { it.reading.syllables.first().tone }
            val result = ArrayList<Entry>(limit)
            // When an unmarked one-syllable Pinyin spelling has the four standard tones,
            // show one attested option for each tone before filling any remaining exact slots.
            for (tone in 1..4) byTone[tone]?.firstOrNull()?.let(result::add)
            val used = result.mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.ZH) }
            exact.asSequence().filterNot { suggestionIdentityKey(it.word, Lang.ZH) in used }
                .take((limit - result.size).coerceAtLeast(0)).forEach(result::add)
            return result
        }

        private fun interleaveToneSignatures(entries: List<Entry>, limit: Int): List<Entry> {
            if (limit <= 0) return emptyList()
            val groups = linkedMapOf<String, ArrayDeque<Entry>>()
            entries.forEach { entry ->
                val signature = toneSignature(entry.reading, entry.reading.letters.length)
                groups.getOrPut(signature) { ArrayDeque() }.addLast(entry)
            }
            val result = ArrayList<Entry>(minOf(limit, entries.size))
            while (result.size < limit && groups.isNotEmpty()) {
                val iterator = groups.values.iterator()
                while (iterator.hasNext() && result.size < limit) {
                    val group = iterator.next()
                    if (group.isNotEmpty()) result += group.removeFirst()
                    if (group.isEmpty()) iterator.remove()
                }
            }
            return result
        }

        private fun toneConstraintsMatch(query: ParsedPinyin, reading: ParsedPinyin): Boolean {
            if (!query.hasExplicitTone) return true
            return query.tonesAtLetters.all { (letterIndex, tone) ->
                reading.syllables.firstOrNull { letterIndex in it.start until it.endExclusive }?.tone == tone
            }
        }

        private fun toneSignature(reading: ParsedPinyin, prefixLength: Int): String = reading.syllables
            .filter { it.start < prefixLength }
            .joinToString(separator = ".") { it.tone.toString() }

        private fun parseReading(raw: String): ParsedPinyin? {
            val tokens = raw.trim().split(Regex("[\\s'’\\-]+")).filter(String::isNotEmpty)
            if (tokens.isEmpty()) return null
            val letters = StringBuilder()
            val syllables = ArrayList<PinyinSyllable>(tokens.size)
            val tones = linkedMapOf<Int, Int>()
            for (token in tokens) {
                val syllable = parsePinyin(token) ?: return null
                if (syllable.letters.isEmpty()) return null
                val start = letters.length
                letters.append(syllable.letters)
                val end = letters.length
                val tone = syllable.tonesAtLetters.values.lastOrNull() ?: 0
                syllables += PinyinSyllable(start, end, tone)
                syllable.tonesAtLetters.forEach { (index, value) -> tones[start + index] = value }
            }
            return ParsedPinyin(letters.toString(), tones, syllables)
        }

        private fun parsePinyin(raw: String): ParsedPinyin? {
            val normalized = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val letters = StringBuilder()
            val tones = linkedMapOf<Int, Int>()
            var lastLetterIndex = -1
            for (char in normalized) {
                when {
                    char.isWhitespace() || char == '\'' || char == '’' || char == '-' -> Unit
                    char in '1'..'5' -> {
                        if (lastLetterIndex < 0) return null
                        tones[lastLetterIndex] = char.digitToInt()
                    }
                    char == ':' -> {
                        if (lastLetterIndex >= 0 && letters[lastLetterIndex] == 'u') {
                            letters.setCharAt(lastLetterIndex, 'v')
                        }
                    }
                    Character.getType(char.code) == Character.NON_SPACING_MARK.toInt() -> {
                        if (lastLetterIndex < 0) return null
                        when {
                            char == '\u0308' && letters[lastLetterIndex] == 'u' -> letters.setCharAt(lastLetterIndex, 'v')
                            char in TONE_MARKS -> tones[lastLetterIndex] = TONE_MARKS.getValue(char)
                        }
                    }
                    char in 'a'..'z' -> {
                        letters.append(char)
                        lastLetterIndex = letters.lastIndex
                    }
                    else -> return null
                }
            }
            if (letters.any { it !in 'a'..'z' && it != 'v' }) return null
            return ParsedPinyin(letters.toString(), tones, emptyList())
        }
    }
}

private val CHINESE_PINYIN_SEQUENCE = Regex(
    "[A-Za-züÜvVāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ\\u0304\\u0301\\u030c\\u0300\\u0308:1-5'’]+(?:\\s+[A-Za-züÜvVāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ\\u0304\\u0301\\u030c\\u0300\\u0308:1-5'’]+)*\\s*$",
)

/** Normalize a trailing Chinese Pinyin composition, retaining spaces between typed syllables. */
internal fun chinesePinyinPrefix(beforeCursor: String): String =
    CHINESE_PINYIN_SEQUENCE.find(beforeCursor)?.value?.trim().orEmpty()

internal fun pinyinToneVariants(base: String): List<String> = when (base.lowercase(Locale.ROOT)) {
    "a" -> listOf("ā", "á", "ǎ", "à")
    "e" -> listOf("ē", "é", "ě", "è")
    "i" -> listOf("ī", "í", "ǐ", "ì")
    "o" -> listOf("ō", "ó", "ǒ", "ò")
    "u" -> listOf("ū", "ú", "ǔ", "ù")
    "v", "ü" -> listOf("ǖ", "ǘ", "ǚ", "ǜ")
    else -> emptyList()
}

internal fun pinyinBaseForToneVariant(variant: String): String? = when (variant.lowercase(Locale.ROOT)) {
    "ā", "á", "ǎ", "à" -> "a"
    "ē", "é", "ě", "è" -> "e"
    "ī", "í", "ǐ", "ì" -> "i"
    "ō", "ó", "ǒ", "ò" -> "o"
    "ū", "ú", "ǔ", "ù" -> "u"
    "ǖ", "ǘ", "ǚ", "ǜ" -> "v"
    else -> null
}

internal data class PinyinToneReplacement(val text: String, val cursorPosition: Int, val replacedIndex: Int)

private fun pinyinVowelBase(character: Char): String? =
    pinyinBaseForToneVariant(character.toString()) ?: when (character.lowercaseChar()) {
        'a', 'e', 'i', 'o', 'u' -> character.lowercaseChar().toString()
        'v', 'ü' -> "v"
        else -> null
    }

private fun isPinyinCombiningMark(character: Char): Boolean =
    Character.getType(character.code) == Character.NON_SPACING_MARK.toInt()

private fun pinyinVowelBaseAt(text: String, index: Int): String? {
    if (index !in text.indices) return null
    var baseIndex = index
    while (baseIndex >= 0 && isPinyinCombiningMark(text[baseIndex])) baseIndex--
    if (baseIndex < 0) return null
    val character = text[baseIndex]
    val base = pinyinVowelBase(character) ?: return null
    var nextIndex = baseIndex + 1
    var hasDiaeresis = false
    while (nextIndex < text.length && isPinyinCombiningMark(text[nextIndex])) {
        if (text[nextIndex] == '\u0308') hasDiaeresis = true
        nextIndex++
    }
    return if (character.lowercaseChar() == 'u' && hasDiaeresis) "v" else base
}

private fun previousPinyinVowelIndex(text: String, beforeExclusive: Int): Int? {
    var index = beforeExclusive - 1
    while (index >= 0 && isPinyinCombiningMark(text[index])) index--
    return index.takeIf { it >= 0 && pinyinVowelBaseAt(text, it) != null }
}

private fun isPinyinRunCharacter(character: Char): Boolean =
    character in 'a'..'z' || character in 'A'..'Z' ||
        pinyinVowelBase(character) != null || isPinyinCombiningMark(character)

/** Find the tone-bearing vowel of the final syllable using standard Hanyu Pinyin placement. */
private fun pinyinToneTargetIndex(beforeCursor: String): Int? {
    if (beforeCursor.isEmpty()) return null
    var runStart = beforeCursor.lastIndex
    while (runStart > 0 && isPinyinRunCharacter(beforeCursor[runStart - 1])) runStart--
    var nucleusEnd = beforeCursor.length
    while (nucleusEnd > runStart && isPinyinCombiningMark(beforeCursor[nucleusEnd - 1])) nucleusEnd--
    val ending = beforeCursor.substring(runStart, nucleusEnd).lowercase(Locale.ROOT)
    when {
        ending.endsWith("ng") -> nucleusEnd -= 2
        ending.endsWith("n") || ending.endsWith("r") -> nucleusEnd--
    }
    var cursor = nucleusEnd
    val reverseVowelIndices = ArrayList<Int>(3)
    while (cursor > runStart) {
        val vowelIndex = previousPinyinVowelIndex(beforeCursor, cursor) ?: break
        if (vowelIndex < runStart) break
        reverseVowelIndices += vowelIndex
        cursor = vowelIndex
    }
    val vowelIndices = reverseVowelIndices.asReversed()
    if (vowelIndices.isEmpty()) return null
    return vowelIndices.firstOrNull { pinyinVowelBaseAt(beforeCursor, it) == "a" }
        ?: vowelIndices.firstOrNull { pinyinVowelBaseAt(beforeCursor, it) == "e" }
        ?: vowelIndices.zipWithNext().firstOrNull { (left, right) ->
            pinyinVowelBaseAt(beforeCursor, left) == "o" && pinyinVowelBaseAt(beforeCursor, right) == "u"
        }?.first
        ?: vowelIndices.lastOrNull()
}

/** Return the four marks for the syllable's correct Hanyu Pinyin tone-bearing vowel. */
internal fun pinyinToneVariantsForInput(typedVowel: String, beforeCursor: String): List<String> {
    val typedBase = typedVowel.singleOrNull()?.let(::pinyinVowelBase) ?: return emptyList()
    val lastBase = pinyinVowelBaseAt(beforeCursor, beforeCursor.lastIndex) ?: return emptyList()
    if (typedBase != lastBase) return emptyList()
    val toneBase = pinyinToneTargetIndex(beforeCursor)?.let { pinyinVowelBaseAt(beforeCursor, it) } ?: typedBase
    return pinyinToneVariants(toneBase)
}

/** Replace the syllable's tone-bearing vowel at a collapsed cursor; do not insert another letter. */
internal fun replacePinyinToneAtCursor(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    toneVariant: String,
): PinyinToneReplacement? {
    if (selectionStart != selectionEnd || selectionStart !in 1..text.length) return null
    val base = pinyinBaseForToneVariant(toneVariant) ?: return null
    val beforeCursor = text.substring(0, selectionStart)
    val replacedIndex = pinyinToneTargetIndex(beforeCursor) ?: return null
    if (pinyinVowelBaseAt(beforeCursor, replacedIndex) != base) return null
    var replacedEndIndex = replacedIndex + 1
    while (replacedEndIndex < selectionStart && isPinyinCombiningMark(text[replacedEndIndex])) replacedEndIndex++
    val replacement = if (text[replacedIndex].isUpperCase()) toneVariant.uppercase(Locale.ROOT) else toneVariant.lowercase(Locale.ROOT)
    val result = text.substring(0, replacedIndex) + replacement + text.substring(replacedEndIndex)
    val cursorPosition = selectionStart - (replacedEndIndex - replacedIndex - 1)
    return PinyinToneReplacement(result, cursorPosition, replacedIndex)
}
