package com.yaman.keyboard.ime

import android.content.Context
import java.text.Normalizer

internal data class JapaneseReadingRecord(
    val reading: String,
    val word: String,
    val romaji: String? = null,
)

/** Script and normalization rules shared by pack validation and Japanese candidate lookup. */
internal object JapaneseScriptPolicy {
    fun normalizeReading(raw: String): String {
        val normalized = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)
        return buildString(normalized.length) {
            normalized.forEach { char ->
                val code = char.code
                when {
                    code in 0x30A1..0x30F6 -> append((code - 0x60).toChar())
                    char == 'ヷ' -> append("わ\u3099")
                    char == 'ヸ' -> append("ゐ\u3099")
                    char == 'ヹ' -> append("ゑ\u3099")
                    char == 'ヺ' -> append("を\u3099")
                    char == 'ヽ' -> append('ゝ')
                    char == 'ヾ' -> append('ゞ')
                    else -> append(char)
                }
            }
        }.let { Normalizer.normalize(it, Normalizer.Form.NFC) }
    }

    fun isJapaneseWord(text: String): Boolean {
        if (text.isEmpty()) return false
        var offset = 0
        var hasJapaneseLetter = false
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            val script = Character.UnicodeScript.of(codePoint)
            val type = Character.getType(codePoint)
            when {
                script == Character.UnicodeScript.HAN ||
                    script == Character.UnicodeScript.HIRAGANA ||
                    script == Character.UnicodeScript.KATAKANA -> hasJapaneseLetter = true
                codePoint in ALLOWED_ITERATION_AND_VOWEL_MARKS -> hasJapaneseLetter = true
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt() -> Unit
                else -> return false
            }
            offset += Character.charCount(codePoint)
        }
        return hasJapaneseLetter
    }

    fun containsKanji(text: String): Boolean {
        var offset = 0
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN || codePoint == 0x3007) return true
            offset += Character.charCount(codePoint)
        }
        return false
    }

    fun isHiraganaReading(text: String): Boolean {
        if (text.isEmpty()) return false
        var offset = 0
        var hasHiragana = false
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            val script = Character.UnicodeScript.of(codePoint)
            val type = Character.getType(codePoint)
            when {
                script == Character.UnicodeScript.HIRAGANA -> hasHiragana = true
                codePoint == 'ー'.code -> Unit
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt() -> Unit
                else -> return false
            }
            offset += Character.charCount(codePoint)
        }
        return hasHiragana
    }

    private val ALLOWED_ITERATION_AND_VOWEL_MARKS = setOf(
        '々'.code, 'ー'.code, 'ゝ'.code, 'ゞ'.code, 'ヽ'.code, 'ヾ'.code, '〻'.code,
    )
}

/** Offline reading-prefix index; record order is the source frequency order. */
internal class JapaneseSuggestionIndex private constructor(
    private val mapped: JapaneseMappedSuggestionIndex?,
    records: List<JapaneseReadingRecord>,
) {
    constructor(records: List<JapaneseReadingRecord>) : this(null, records)

    private data class Entry(val reading: String, val word: String, val romaji: String, val sourceOrder: Int)

    private val entries = records.mapIndexedNotNull { index, record ->
        val reading = JapaneseScriptPolicy.normalizeReading(record.reading)
        if (!JapaneseScriptPolicy.isHiraganaReading(reading) ||
            !JapaneseScriptPolicy.containsKanji(record.word) ||
            !isLearnableSuggestionWord(record.word, Lang.JA)
        ) return@mapIndexedNotNull null
        val romaji = record.romaji?.takeIf { it.isNotEmpty() } ?: JapaneseRomajiTransliterator.romanize(reading)
        Entry(reading, record.word, romaji, index)
    }
    private val byWord = entries.groupBy(Entry::word)
    private val byInitial = entries.groupBy { it.reading.substring(0, Character.charCount(it.reading.codePointAt(0))) }
    private val byRomajiInitial = entries.groupBy { it.romaji.firstOrNull()?.toString().orEmpty() }

    val isEmpty: Boolean get() = mapped?.isEmpty ?: entries.isEmpty()

    fun topCandidates(maxSuggestions: Int): List<String> = mapped?.topCandidates(maxSuggestions) ?: entries.asSequence()
        .filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) }
        .distinctBy { suggestionIdentityKey(it.word, Lang.JA) }
        .take(maxSuggestions.coerceIn(0, 7))
        .map(Entry::word)
        .toList()

    fun suggest(
        input: String,
        maxSuggestions: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
    ): List<String> {
        mapped?.let { return it.suggest(input, maxSuggestions, learned, suppressedCandidates) }
        val query = parseQuery(input) ?: return emptyList()
        val limit = maxSuggestions.coerceIn(1, entries.size.coerceAtLeast(1))
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.JA) }
        val seen = hashSetOf<String>()
        val candidates = when {
            query.kana != null -> {
                val first = query.kana.substring(0, Character.charCount(query.kana.codePointAt(0)))
                byInitial[first].orEmpty().asSequence().filter { it.reading.startsWith(query.kana) }
            }
            else -> {
                val first = query.romaji!!.first().toString()
                byRomajiInitial[first].orEmpty().asSequence().filter { it.romaji.startsWith(query.romaji) }
            }
        }
        return candidates
            .filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) }
            .filterNot { suggestionIdentityKey(it.word, Lang.JA) in suppressed }
            .filter { seen.add(suggestionIdentityKey(it.word, Lang.JA)) }
            .sortedWith(
                compareByDescending<Entry> { learned[suggestionIdentityKey(it.word, Lang.JA)] ?: 0 }
                    .thenBy { it.sourceOrder },
            )
            .take(limit)
            .map(Entry::word)
            .toList()
    }

    fun matchesInput(word: String, input: String): Boolean {
        mapped?.let { return it.matchesInput(word, input) }
        val query = parseQuery(input) ?: return false
        return byWord[word].orEmpty().any { entry ->
            if (query.kana != null) entry.reading.startsWith(query.kana)
            else entry.romaji.startsWith(query.romaji!!)
        }
    }

    private data class LookupQuery(val kana: String? = null, val romaji: String? = null)

    private fun parseQuery(input: String): LookupQuery? {
        val kana = JapaneseScriptPolicy.normalizeReading(input)
        if (JapaneseScriptPolicy.isHiraganaReading(kana)) return LookupQuery(kana = kana)
        val romaji = JapaneseRomajiTransliterator.normalizeQuery(input) ?: return null
        return LookupQuery(romaji = romaji)
    }

    companion object {
        fun openBundled(context: Context): JapaneseSuggestionIndex =
            JapaneseSuggestionIndex(JapaneseMappedSuggestionIndex.openBundled(context), emptyList())

        internal fun fromMappedForTest(mapped: JapaneseMappedSuggestionIndex): JapaneseSuggestionIndex =
            JapaneseSuggestionIndex(mapped, emptyList())
    }
}
