package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Offline suggestions with language-matched bundled vocabulary and on-device learned words. */
class SuggestionEngine private constructor(
    private val englishWords: List<String>,
    private val englishNextWords: Map<String, List<String>>,
    private val arabicWords: List<String>,
    private val arabicNextWords: Map<String, List<String>>,
    private val arabicCorpusNextWords: Map<String, List<String>> = emptyMap(),
    private val arabicDialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty(),
    private val arabicCorpusWords: List<String> = emptyList(),
    private val arabicNovelWords: NovelArabicWordShardRepository? = null,
) {
    fun suggest(
        prefix: String,
        beforeWord: String,
        learned: Map<String, Int> = emptyMap(),
        enabled: Boolean = true,
        learnedNextWords: Map<String, Map<String, Int>> = emptyMap(),
        language: Lang = Lang.EN,
        learnedRecentNextWords: Map<String, List<String>> = emptyMap(),
        personalArabicPhrases: Map<String, Int> = emptyMap(),
        acceptedDialectPrefixes: Set<List<String>> = emptySet(),
        dialectProfile: Map<String, Int> = emptyMap(),
        maxSuggestions: Int = if (language == Lang.AR) 4 else 3,
        suppressedCandidates: Set<String> = emptySet(),
        learnedSentenceStartNextWords: Map<String, Map<String, Int>> = emptyMap(),
        learnedRecentSentenceStartNextWords: Map<String, List<String>> = emptyMap(),
        learnedRecentWords: List<String> = emptyList(),
    ): List<String> = suggestLanguage(
        prefix = prefix,
        beforeWord = beforeWord,
        learned = learned,
        enabled = enabled,
        learnedNextWords = learnedNextWords,
        learnedRecentNextWords = learnedRecentNextWords,
        learnedSentenceStartNextWords = learnedSentenceStartNextWords,
        learnedRecentSentenceStartNextWords = learnedRecentSentenceStartNextWords,
        learnedRecentWords = learnedRecentWords,
        language = language,
        dialectProfile = dialectProfile,
        limit = maxSuggestions.coerceIn(1, 7),
        suppressedCandidates = suppressedCandidates,
    )

    private fun suggestLanguage(
        prefix: String,
        beforeWord: String,
        learned: Map<String, Int>,
        enabled: Boolean,
        learnedNextWords: Map<String, Map<String, Int>>,
        learnedRecentNextWords: Map<String, List<String>>,
        learnedSentenceStartNextWords: Map<String, Map<String, Int>>,
        learnedRecentSentenceStartNextWords: Map<String, List<String>>,
        learnedRecentWords: List<String>,
        language: Lang,
        dialectProfile: Map<String, Int>,
        limit: Int,
        suppressedCandidates: Set<String>,
    ): List<String> {
        val prefixKey = normalizeSuggestionText(prefix, language)
        val contextWords = suggestionContextWords(beforeWord, language)
        val ordered = linkedMapOf<String, String>()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }

        val regularCounts = linkedMapOf<String, Map<String, Int>>()
        val sentenceCounts = linkedMapOf<String, Map<String, Int>>()
        learnedNextWords.forEach { (context, followers) ->
            when {
                context == LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT -> Unit
                context.startsWith(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX) ->
                    sentenceCounts[context.removePrefix(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)] = followers
                else -> regularCounts[context] = followers
            }
        }
        sentenceCounts.putAll(learnedSentenceStartNextWords)

        val regularRecent = learnedRecentNextWords.filterKeys {
            it != LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT &&
                !it.startsWith(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)
        }
        val sentenceRecent = linkedMapOf<String, List<String>>()
        learnedRecentNextWords.forEach { (context, followers) ->
            if (context.startsWith(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)) {
                sentenceRecent[context.removePrefix(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)] = followers
            }
        }
        sentenceRecent.putAll(learnedRecentSentenceStartNextWords)
        val personalRecent = learnedRecentWords.ifEmpty {
            learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty()
        }
        val staticNextWords = when (language) {
            Lang.AR -> arabicNextWords
            Lang.EN -> englishNextWords
        }
        val corpusNextWords = when (language) {
            Lang.AR -> arabicCorpusNextWords
            Lang.EN -> emptyMap()
        }
        val dictionaryWords = when (language) {
            Lang.AR -> arabicWords
            Lang.EN -> englishWords
        }

        fun add(candidateText: String, personal: Boolean = false): Boolean {
            val candidate = candidateText.trim()
            if (!isLearnableSuggestionWord(candidate, language)) return false
            val identity = suggestionIdentityKey(candidate, language)
            if ((prefixKey.isNotEmpty() && !identity.startsWith(prefixKey)) || identity in suppressed) return false
            if (!personal && SharedSuggestionPolicy.containsBlockedWord(candidate)) return false
            if (identity in ordered) return false
            ordered[identity] = candidate
            return true
        }

        fun addAll(candidates: Iterable<String>, personal: Boolean = false) {
            for (candidate in candidates) {
                if (ordered.size >= limit) return
                add(candidate, personal)
            }
        }

        fun recentForContext(source: Map<String, List<String>>, normalizedContext: String): List<String> {
            val unique = linkedMapOf<String, String>()
            source.entries
                .filter { contextKey(it.key.split(' '), language) == normalizedContext }
                .forEach { (_, candidates) ->
                    candidates.forEach { candidate ->
                        val key = suggestionIdentityKey(candidate, language)
                        if (key !in unique) unique[key] = candidate
                    }
                }
            return unique.values.toList()
        }

        fun countOrderForContext(source: Map<String, Map<String, Int>>, normalizedContext: String): List<String> {
            val candidates = linkedMapOf<String, Pair<String, Int>>()
            source.entries
                .filter { contextKey(it.key.split(' '), language) == normalizedContext }
                .forEach { (_, followers) ->
                    followers.forEach { (candidate, count) ->
                        val key = suggestionIdentityKey(candidate, language)
                        val old = candidates[key]
                        if (old == null || count > old.second) candidates[key] = candidate to count
                    }
                }
            return candidates.values.sortedByDescending { it.second }.map { it.first }
        }

        fun staticContextCandidates(source: Map<String, List<String>>, normalizedContext: String): List<String> =
            source.entries
                .filter { contextKey(it.key.split(' '), language) == normalizedContext }
                .flatMap { it.value }

        var corpusSlots = 0
        fun addCorpusCandidates(candidates: Iterable<String>) {
            if (language != Lang.AR) return
            for (candidate in candidates) {
                if (ordered.size >= limit || corpusSlots >= MAX_ARABIC_CORPUS_SUGGESTIONS) return
                if (add(candidate)) corpusSlots++
            }
        }

        if (enabled && contextWords.isNotEmpty()) {
            // 1. Continuations learned after the same phrase at the start of a sentence.
            for (size in minOf(contextWords.size, LocalSuggestionLearningData.DEFAULT_MAX_CONTEXT_WORDS) downTo 1) {
                val key = contextKey(contextWords.take(size), language)
                addAll(recentForContext(sentenceRecent, key), personal = true)
                addAll(countOrderForContext(sentenceCounts, key), personal = true)
            }

            // 2. The same multiword phrase when it appeared elsewhere in a sentence.
            for (size in minOf(contextWords.size, LocalSuggestionLearningData.DEFAULT_MAX_CONTEXT_WORDS) downTo 2) {
                val key = contextKey(contextWords.takeLast(size), language)
                addAll(recentForContext(regularRecent, key), personal = true)
                addAll(countOrderForContext(regularCounts, key), personal = true)
            }
        }

        if (contextWords.isEmpty()) {
            if (enabled) {
                addAll(recentForContext(sentenceRecent, ""), personal = true)
                addAll(countOrderForContext(sentenceCounts, ""), personal = true)
            }
        } else {
            // 3. Words that followed the immediately preceding word.
            val key = contextKey(listOf(contextWords.last()), language)
            if (enabled) {
                addAll(recentForContext(regularRecent, key), personal = true)
                addAll(countOrderForContext(regularCounts, key), personal = true)
            }
        }

        // 4. Newest unique personal words, then 5. the language's bundled dictionary.
        if (enabled && ordered.size < limit) {
            val personalWords = personalRecent + learned.entries.sortedByDescending { it.value }.map { it.key }
            addAll(personalWords, personal = true)
        }
        if (ordered.size < limit) {
            if (contextWords.isEmpty() && prefixKey.isEmpty()) {
                addCorpusCandidates(corpusNextWords["^"].orEmpty())
                addAll(staticNextWords["^"].orEmpty())
            } else if (contextWords.isNotEmpty()) {
                val queried = linkedSetOf<String>()
                for (size in minOf(contextWords.size, LocalSuggestionLearningData.DEFAULT_MAX_CONTEXT_WORDS) downTo 1) {
                    val key = contextKey(contextWords.takeLast(size), language)
                    queried += key
                    addCorpusCandidates(staticContextCandidates(corpusNextWords, key))
                    addAll(staticContextCandidates(staticNextWords, key))
                }
                val previousKey = contextKey(listOf(contextWords.last()), language)
                if (previousKey !in queried) {
                    addCorpusCandidates(staticContextCandidates(corpusNextWords, previousKey))
                    addAll(staticContextCandidates(staticNextWords, previousKey))
                }
            }
            if (language == Lang.AR && ordered.size < limit) {
                addAll(arabicDialectSuggestions.nextWords(contextWords, prefix, contextWords.isEmpty(), dialectProfile).map { it.text })
            }
        }
        if (ordered.size < limit && prefixKey.isNotEmpty()) {
            if (language == Lang.AR) {
                for (word in arabicCorpusWords) {
                    if (ordered.size >= limit || corpusSlots >= MAX_ARABIC_CORPUS_SUGGESTIONS) break
                    if (add(word)) corpusSlots++
                }
                if (ordered.size < limit) {
                    arabicNovelWords?.candidatesForPrefix(
                        prefix = prefix,
                        maxCandidates = maxOf(limit * 4, 28),
                        excludedWords = suppressedCandidates + ordered.values,
                    ).orEmpty().forEach { if (ordered.size < limit) add(it) }
                }
            }
            for (word in dictionaryWords) {
                if (ordered.size >= limit) break
                add(word)
            }
            if (ordered.size < limit && contextWords.isEmpty()) {
                addCorpusCandidates(corpusNextWords["^"].orEmpty())
                addAll(staticNextWords["^"].orEmpty())
            }
        } else if (ordered.size < limit) {
            addAll(dictionaryWords)
        }

        val sentenceStart = contextWords.isEmpty()
        return ordered.values.take(limit).map { format(SharedSuggestionPolicy.maskText(it), prefix, sentenceStart) }
    }

    private fun format(word: String, prefix: String, sentenceStart: Boolean): String {
        if (word == "i" || word.startsWith("i'")) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        if (prefix.isNotEmpty()) {
            if (prefix.length > 1 && prefix == prefix.uppercase(Locale.ROOT)) return word.uppercase(Locale.ROOT)
            if (prefix[0].isUpperCase()) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        } else if (sentenceStart) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        return word
    }

    companion object {
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        private const val MAX_ARABIC_PHRASE_WORDS = 9

        fun load(context: Context): SuggestionEngine = load(context, ArabicDialectSuggestions.load(context))

        internal fun load(
            context: Context,
            arabicDialectSuggestions: ArabicDialectSuggestions,
        ): SuggestionEngine {
            val englishWords = readWords(context, "suggestion_words.txt", listOf("the", "to", "and", "of", "a", "in", "i", "is", "for", "that", "you", "it"))
            val englishNext = readNextWords(context, "next_words.json")
            val arabicFallback = listOf("أنا", "هو", "هي", "نحن", "هذا", "هذه", "كيف", "ماذا", "هل", "من", "نعم", "لا")
            val arabicWords = readWords(context, "suggestion_words_ar.txt", arabicFallback)
                .filter { isSuggestionLanguageText(it, Lang.AR) }
            val arabicCorpusWords = readWords(context, "suggestion_words_ar_corpus.txt", emptyList())
                .filter { isLearnableSuggestionWord(it, Lang.AR) }.distinct()
            val arabicNext = readNextWords(context, "next_words_ar.json")
            val corpusNext = readNextWords(context, "next_words_ar_corpus.json")
            return SuggestionEngine(
                englishWords,
                englishNext,
                arabicWords,
                arabicNext,
                corpusNext,
                arabicDialectSuggestions,
                arabicCorpusWords,
                NovelArabicWordShardRepository { asset -> context.assets.open(asset) },
            )
        }

        private fun readWords(context: Context, asset: String, fallback: List<String>): List<String> = runCatching {
            context.assets.open(asset).bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() && !SharedSuggestionPolicy.containsBlockedWord(it) }.toList()
            }
        }.getOrDefault(fallback)

        private fun readNextWords(context: Context, asset: String): Map<String, List<String>> = runCatching {
            val text = context.assets.open(asset).bufferedReader().use { it.readText() }
            val obj = JSONObject(text)
            buildMap<String, List<String>> {
                obj.keys().forEach { key ->
                    val arr = obj.getJSONArray(key)
                    if (!SharedSuggestionPolicy.containsBlockedWord(key)) {
                        put(key, (0 until arr.length()).map { arr.getString(it) }
                            .filterNot(SharedSuggestionPolicy::containsBlockedWord))
                    }
                }
            }
        }.getOrDefault(emptyMap())

        internal fun defaultForTests(
            dialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty(),
            corpusNextWords: Map<String, List<String>> = emptyMap(),
            arabicCorpusWords: List<String> = emptyList(),
            englishWords: List<String> = listOf("the", "to", "there", "their", "then", "this", "thanks", "think", "hello", "help", "world", "work"),
            englishNextWords: Map<String, List<String>> = mapOf(
                "^" to listOf("i", "the", "what"),
                "i" to listOf("am", "have", "was"),
                "thank you" to listOf("for", "so", "very"),
            ),
            novelArabicWords: NovelArabicWordShardRepository? = null,
        ) = SuggestionEngine(
            englishWords,
            englishNextWords,
            listOf("أنا", "أريد", "أحتاج", "أحب", "أذهب", "أدرس", "أعمل", "بخير", "اليوم", "هذا", "هذه", "كيف", "ماذا", "هل", "نعم", "لا"),
            mapOf("^" to listOf("أنا", "هذا", "هذه", "كيف", "ماذا"), "أنا" to listOf("بخير", "أريد", "أحب", "أحتاج", "أعمل"), "شكرا لك" to listOf("جزيلا", "كثيرا", "على", "يا")),
            corpusNextWords,
            dialectSuggestions,
            arabicCorpusWords,
            novelArabicWords,
        )
    }
}

internal fun corpusContext(text: String): List<String> {
    val cleaned = text.replace(Regex("\\[[^]]*]"), " ").replace(Regex("\\([^)]*\\)"), " ")
        .split(Regex("[.!?؟۔\\n]+" )).lastOrNull().orEmpty()
    val tokens = Regex("[\\p{L}\\p{M}\\d]+(?:['’][\\p{L}\\p{M}]+)*").findAll(cleaned).map { it.value }.toList()
    val lastBarrier = tokens.indexOfLast { !isSuggestionLanguageText(it, Lang.AR) }
    return tokens.drop(lastBarrier + 1).filter { isSuggestionLanguageText(it, Lang.AR) }
        .map { it.lowercase(Locale.ROOT) }.takeLast(24)
}

private const val MAX_ARABIC_CORPUS_SUGGESTIONS = 4

private fun startsWithSuggestionPrefix(candidate: String, prefix: String, language: Lang): Boolean {
    if (prefix.isEmpty()) return true
    return normalizeSuggestionText(candidate, language).startsWith(normalizeSuggestionText(prefix, language))
}

internal fun normalizeSuggestionText(text: String, language: Lang): String {
    if (language == Lang.AR) return normalizeArabicSuggestionPrefix(text)
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    return buildString {
        decomposed.forEach { char ->
            val type = Character.getType(char.code)
            if (type != Character.NON_SPACING_MARK.toInt() &&
                type != Character.COMBINING_SPACING_MARK.toInt() &&
                type != Character.ENCLOSING_MARK.toInt()
            ) append(char)
        }
    }
}

internal fun normalizeArabicSuggestionPrefix(text: String): String = buildString {
    text.lowercase(Locale.ROOT).forEach { char ->
        when {
            char == 'ـ' -> Unit
            Character.getType(char.code) in setOf(
                Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt(),
            ) -> Unit
            char in "أإآٱ" -> append('ا')
            char == 'ى' -> append('ي')
            else -> append(char)
        }
    }
}

/** True only when every letter in a candidate belongs to the selected language's script. */
internal fun isSuggestionLanguageText(text: String, language: Lang): Boolean {
    val script = language.suggestionScript
    var hasLetter = false
    for (char in text) {
        when {
            char.isLetter() -> {
                hasLetter = true
                if (Character.UnicodeScript.of(char.code) != script) return false
            }
            Character.getType(char.code) in setOf(
                Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(),
            ) -> Unit
            char == '\'' || char == '’' -> Unit
            else -> return false
        }
    }
    return hasLetter
}

private val LEARNABLE_WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")

internal fun isLearnableSuggestionWord(text: String, language: Lang): Boolean {
    val word = text.trim().lowercase(Locale.ROOT)
    return LEARNABLE_WORD_REGEX.matches(word) &&
        word.codePointCount(0, word.length) in 1..40 &&
        isSuggestionLanguageText(word, language)
}

private val SUGGESTION_CANDIDATE_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*(?:\\s+[\\p{L}][\\p{L}\\p{M}'’]*){0,3}")

internal fun isSuggestionLanguageCandidate(text: String, language: Lang): Boolean {
    val candidate = text.trim()
    return SUGGESTION_CANDIDATE_REGEX.matches(candidate) &&
        candidate.split(Regex("\\s+")).all { isSuggestionLanguageText(it, language) }
}

internal fun isSuggestionCandidateForLanguage(text: String, language: Lang): Boolean =
    if (language == Lang.AR) isSuggestionLanguageCandidate(text, language) else isLearnableSuggestionWord(text, language)
