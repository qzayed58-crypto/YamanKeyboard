package com.yaman.keyboard.ime

import android.content.Context
import java.util.Locale

internal data class DialectSuggestionCandidate(val text: String, val score: Double)

/** Previously accepted words authorize a remainder only while they are still the current context. */
internal fun activeDialectPrefixes(
    contextWords: List<String>,
    acceptedTrail: List<String>,
    acceptedPrefixes: Set<List<String>>,
): Set<List<String>> = if (acceptedTrail.size >= 2 && contextWords.takeLast(acceptedTrail.size) == acceptedTrail) {
    acceptedPrefixes
} else {
    emptySet()
}

/** Find completed corpus phrases without allowing arbitrary long or sensitive candidates into learning. */
internal fun completedDialectFavorites(
    corpus: ArabicDialectSuggestions,
    contextBefore: String,
    candidate: String,
): List<String> {
    val key = candidate.trim().lowercase(Locale.ROOT)
    val previousRawToken = contextBefore.trimEnd().split(Regex("\\s+")).lastOrNull().orEmpty()
    if (!isPlainLearningText(key, Lang.AR) || previousRawToken.contains('@') || previousRawToken.any(Char::isDigit)) return emptyList()
    val words = Regex("[\\p{L}][\\p{L}\\p{M}'’]*").findAll("$contextBefore $key")
        .map { it.value.lowercase(Locale.ROOT) }.filter { isSuggestionLanguageText(it, Lang.AR) }.toList()
    return corpus.phrasesEndingWith(words)
}

private data class DialectPhrase(
    val dialect: String,
    val words: List<String>,
    val text: String,
)

private data class DialectTransition(
    val nextWord: String,
    val dialect: String,
)

/** Offline phrase seeds and dialect scoring, loaded only from the bundled asset. */
internal class ArabicDialectSuggestions private constructor(
    private val phrases: List<DialectPhrase>,
) {
    val phraseCount: Int get() = phrases.size
    val dialectNames: Set<String> by lazy { phrases.mapTo(linkedSetOf()) { it.dialect } }
    private val knownPhraseTexts by lazy { phrases.mapTo(hashSetOf()) { it.text } }

    private val nextByPreviousWord: Map<String, List<DialectTransition>> by lazy {
        buildMap<String, MutableList<DialectTransition>> {
            phrases.forEach { phrase ->
                phrase.words.firstOrNull()?.let { firstWord ->
                    getOrPut("") { mutableListOf() } += DialectTransition(firstWord, phrase.dialect)
                }
                phrase.words.zipWithNext().forEach { (previousWord, nextWord) ->
                    getOrPut(normalizeArabicSuggestionPrefix(previousWord)) { mutableListOf() } +=
                        DialectTransition(nextWord, phrase.dialect)
                }
            }
        }
    }

    private val prefixes: Set<List<String>> by lazy {
        phrases.flatMapTo(hashSetOf()) { phrase ->
            (2..minOf(MAX_TRACKED_PREFIX_WORDS, phrase.words.lastIndex)).map { phrase.words.take(it) }
        }
    }

    private val dialectsByNgram: Map<String, Set<String>> by lazy {
        val result = linkedMapOf<String, MutableSet<String>>()
        phrases.forEach { phrase ->
            for (size in 1..minOf(MAX_CONTEXT_WORDS + 1, phrase.words.size)) {
                phrase.words.windowed(size).forEach { ngram ->
                    val key = "$size|${ngram.joinToString(" ")}"
                    result.getOrPut(key) { linkedSetOf() }.add(phrase.dialect)
                }
            }
        }
        result
    }

    private val phrasesByLastWord: Map<String, List<DialectPhrase>> by lazy {
        phrases.groupBy { it.words.last() }
    }

    /** Build all corpus-derived indexes while the IME is loading assets off the UI thread. */
    fun prepareForKeyboard() {
        dialectNames
        knownPhraseTexts
        nextByPreviousWord
        prefixes
        dialectsByNgram
        phrasesByLastWord
    }

    // Classification note only: these accessors expose the phrase asset's words and
    // transitions so SuggestionEngine can fold them into its single Arabic pool.
    /** Every distinct word appearing in the phrases, in first-appearance order. */
    fun seedWords(): List<String> = phrases.flatMap { it.words }.distinct()

    /** Previous-word -> following-word transitions; "" holds phrase-opening words. */
    fun nextWordTransitions(): Map<String, List<String>> =
        nextByPreviousWord.mapValues { (_, transitions) -> transitions.map { it.nextWord } }

    fun hasPhrasePrefix(words: List<String>): Boolean = words.map(::normalizeWord) in prefixes

    /** Returns one-word candidates only, ranked by context specificity and local dialect evidence. */
    fun nextWords(
        contextWords: List<String>,
        prefix: String,
        sentenceStart: Boolean,
        dialectProfile: Map<String, Int>,
        limit: Int = 24,
    ): List<DialectSuggestionCandidate> {
        val normalizedPrefix = normalizeArabicSuggestionPrefix(prefix)
        val context = contextWords.map(::normalizeWord).filter(String::isNotBlank)
        val previousWord = if (sentenceStart || context.isEmpty()) "" else
            normalizeArabicSuggestionPrefix(context.last())
        val scores = linkedMapOf<String, Double>()
        nextByPreviousWord[previousWord].orEmpty().forEach { transition ->
            val next = transition.nextWord
            if (!normalizeArabicSuggestionPrefix(next).startsWith(normalizedPrefix)) return@forEach
            val contextBoost = if (previousWord.isEmpty()) 0.0 else 220.0
            val score = 180.0 + contextBoost + dialectBoost(transition.dialect, dialectProfile)
            scores[next] = (scores[next] ?: 0.0) + score
        }
        return scores.entries.sortedByDescending { it.value }
            .take(limit).map { DialectSuggestionCandidate(it.key, it.value) }
    }

    /** Returns a phrase remainder only after the matching first two words were accepted. */
    fun remainingPhrases(
        contextWords: List<String>,
        acceptedPrefixes: Set<List<String>>,
        dialectProfile: Map<String, Int>,
        limit: Int = 1,
    ): List<DialectSuggestionCandidate> {
        if (acceptedPrefixes.none { it.size >= 2 }) return emptyList()
        val context = contextWords.map(::normalizeWord).filter(String::isNotBlank)
        val scores = linkedMapOf<String, Double>()
        phrases.forEach { phrase ->
            acceptedPrefixes.forEach prefixLoop@{ rawPrefix ->
                val prefix = rawPrefix.map(::normalizeWord)
                if (prefix.size < 2 || phrase.words.size <= prefix.size || phrase.words.take(prefix.size) != prefix) return@prefixLoop
                val lastStart = context.size - prefix.size
                if (lastStart < 0) return@prefixLoop
                for (start in 0..lastStart) {
                    if (context.subList(start, start + prefix.size) != prefix) continue
                    var consumed = prefix.size
                    var contextIndex = start + prefix.size
                    while (contextIndex < context.size && consumed < phrase.words.size &&
                        context[contextIndex] == phrase.words[consumed]) {
                        consumed++
                        contextIndex++
                    }
                    if (contextIndex != context.size || consumed >= phrase.words.size) continue
                    val remaining = phrase.words.drop(consumed).joinToString(" ")
                    val score = 2400.0 + prefix.size * 180.0 + dialectBoost(phrase.dialect, dialectProfile)
                    scores[remaining] = maxOf(scores[remaining] ?: Double.NEGATIVE_INFINITY, score)
                }
            }
        }
        return scores.entries.sortedByDescending { it.value }
            .take(limit).map { DialectSuggestionCandidate(it.key, it.value) }
    }

    /** Aggregate local evidence only; no typed words or phrases leave the device. */
    fun evidenceFor(contextWords: List<String>, completedWords: List<String>): Map<String, Int> {
        val evidence = linkedMapOf<String, Int>()
        var context = contextWords.map(::normalizeWord).filter(String::isNotBlank).takeLast(MAX_CONTEXT_WORDS)
        completedWords.map(::normalizeWord).filter(String::isNotBlank).forEach { word ->
            for (contextSize in 0..minOf(MAX_CONTEXT_WORDS, context.size)) {
                val ngram = (context.takeLast(contextSize) + word).joinToString(" ")
                val dialects = dialectsByNgram["${contextSize + 1}|$ngram"].orEmpty()
                if (dialects.isEmpty()) continue
                val weight = when (contextSize) {
                    0 -> 1
                    1 -> 2
                    2 -> 4
                    else -> 7
                }
                val perDialect = maxOf(1, weight / dialects.size)
                dialects.forEach { dialect -> evidence[dialect] = (evidence[dialect] ?: 0) + perDialect }
            }
            context = (context + word).takeLast(MAX_CONTEXT_WORDS)
        }
        return evidence
    }

    /** A phrase becomes a favorite only after a complete corpus phrase is used locally. */
    fun phrasesEndingWith(words: List<String>): List<String> {
        val normalized = words.map(::normalizeWord).filter(String::isNotBlank)
        val lastWord = normalized.lastOrNull() ?: return emptyList()
        return phrasesByLastWord[lastWord].orEmpty()
            .asSequence()
            .filter { it.words.size <= normalized.size && normalized.takeLast(it.words.size) == it.words }
            .sortedByDescending { it.words.size }
            .distinctBy { it.text }
            .map { it.text }
            .take(MAX_FAVORITE_MATCHES)
            .toList()
    }

    fun containsPhrase(text: String): Boolean = normalizePhrase(text) in knownPhraseTexts

    private fun dialectBoost(dialect: String, profile: Map<String, Int>): Double {
        val highest = profile.values.maxOrNull()?.coerceAtLeast(0) ?: 0
        if (highest == 0) return 0.0
        return (profile[dialect]?.coerceAtLeast(0)?.toDouble() ?: 0.0) / highest * PROFILE_BOOST
    }

    companion object {
        private const val MAX_CONTEXT_WORDS = 3
        private const val MAX_TRACKED_PREFIX_WORDS = 4
        private const val MAX_FAVORITE_MATCHES = 8
        private const val PROFILE_BOOST = 300.0
        private val HEADER = Regex("^\\s*\\d+\\.\\s*اللهجة\\s*(.+?)\\s*\\(.*$")
        private val WORD = Regex("[\\p{L}][\\p{L}\\p{M}]*")

        fun empty() = ArabicDialectSuggestions(emptyList())

        fun fromText(text: String): ArabicDialectSuggestions {
            var dialect = ""
            val phrases = mutableListOf<DialectPhrase>()
            text.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                val header = HEADER.matchEntire(line)
                if (header != null) {
                    dialect = header.groupValues[1].trim()
                    return@forEach
                }
                if (dialect.isBlank() || line.isBlank() || line.startsWith('#') || line.startsWith('=')) return@forEach
                val words = WORD.findAll(line).map { normalizeWord(it.value) }.toList()
                if (words.size !in 3..9 || words.any { !isSuggestionLanguageText(it, Lang.AR) }) return@forEach
                phrases += DialectPhrase(dialect = dialect, words = words, text = words.joinToString(" "))
            }
            return ArabicDialectSuggestions(phrases)
        }

        fun load(context: Context): ArabicDialectSuggestions = runCatching {
            context.assets.open("arabic_dialect_phrases.txt").bufferedReader().use { fromText(it.readText()) }
        }.getOrDefault(empty())

        private fun normalizeWord(word: String): String = word.trim().lowercase(Locale.ROOT)
        private fun normalizePhrase(text: String): String = WORD.findAll(text).joinToString(" ") { normalizeWord(it.value) }
    }
}
