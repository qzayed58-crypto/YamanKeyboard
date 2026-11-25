package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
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
    ): List<String> {
        val p = prefix.lowercase(Locale.ROOT)
        val suggestionLimit = maxSuggestions.coerceIn(1, 7)
        val words = if (language == Lang.AR) arabicWords else englishWords
        val corpusWords = if (language == Lang.AR) arabicCorpusWords else emptyList()
        val nextWords = if (language == Lang.AR) arabicNextWords else englishNextWords
        val corpusNextWords = if (language == Lang.AR) arabicCorpusNextWords else emptyMap()
        val contextWords = WORD_REGEX.findAll(beforeWord)
            .map { it.value.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, language) }
            .toList()
        val previous = contextWords.lastOrNull().orEmpty()
        val previousTwo = if (contextWords.size > 1) contextWords.takeLast(2).joinToString(" ") else previous
        val previousThree = if (language == Lang.AR && contextWords.size > 2) contextWords.takeLast(3).joinToString(" ") else previousTwo
        val sentence = beforeWord.trimEnd()
        val sentenceStart = sentence.isEmpty() || sentence.endsWith('.') || sentence.endsWith('!') ||
            sentence.endsWith('?') || sentence.endsWith('؟') || sentence.endsWith('۔') || sentence.endsWith('\n')
        val scores = linkedMapOf<String, Double>()
        val priorities = linkedMapOf<String, Int>()
        val dialectRemainderKeys = linkedSetOf<String>()
        val recentContextKeys = linkedSetOf<String>()
        val corpusResultKeys = linkedSetOf<String>()
        val novelResultKeys = linkedSetOf<String>()

        fun add(
            word: String,
            score: Double,
            priority: Int = 1,
            allowArabicPhrase: Boolean = false,
            allowRepeat: Boolean = false,
            allowPersonalWords: Boolean = false,
        ): Boolean {
            val candidate = word.trim().lowercase(Locale.ROOT)
            val validLongArabicPhrase = allowArabicPhrase && language == Lang.AR &&
                candidate.split(Regex("\\s+")).filter(String::isNotBlank).let { parts ->
                    parts.size in 1..MAX_ARABIC_PHRASE_WORDS && parts.all { isSuggestionLanguageText(it, Lang.AR) }
                }
            if (candidate.isBlank() || candidate in suppressedCandidates ||
                (!allowPersonalWords && SharedSuggestionPolicy.containsBlockedWord(candidate)) ||
                (!isSuggestionCandidateForLanguage(candidate, language) && !validLongArabicPhrase) ||
                (p.isNotEmpty() && !startsWithSuggestionPrefix(candidate, p, language)) ||
                (p.isEmpty() && candidate == previous && !allowRepeat)) return false
            val existingPriority = priorities[candidate]
            when {
                existingPriority == null || priority > existingPriority -> {
                    priorities[candidate] = priority
                    scores[candidate] = score
                }
                existingPriority == priority -> scores[candidate] = (scores[candidate] ?: 0.0) + score
            }
            return true
        }

        fun addCorpusCandidate(word: String, score: Double, allowRepeat: Boolean = false) {
            val candidate = word.trim().lowercase(Locale.ROOT)
            if (candidate in corpusResultKeys || corpusResultKeys.size >= MAX_ARABIC_CORPUS_SUGGESTIONS) return
            if (isLearnableSuggestionWord(candidate, Lang.AR) && add(candidate, score, allowRepeat = allowRepeat)) {
                corpusResultKeys += candidate
            }
        }

        fun addNovelCandidate(word: String, score: Double) {
            val candidate = word.trim().lowercase(Locale.ROOT)
            if (candidate in corpusResultKeys || candidate in novelResultKeys || novelResultKeys.size >= suggestionLimit) return
            if (isLearnableSuggestionWord(candidate, Lang.AR) && add(candidate, score)) {
                novelResultKeys += candidate
            }
        }

        fun addRecentContext(context: String, firstScore: Double): Boolean {
            val recent = learnedRecentNextWords[context].orEmpty().take(7)
            if (recent.isEmpty()) return false
            var matched = false
            recent.forEachIndexed { index, word ->
                val candidate = word.trim().lowercase(Locale.ROOT)
                if (add(
                        candidate,
                        firstScore - index * 20.0,
                        priority = 5,
                        allowArabicPhrase = language == Lang.AR,
                        allowPersonalWords = true,
                    ) && candidate in scores
                ) {
                    if (priorities[candidate] == 5) recentContextKeys += candidate
                    matched = true
                }
            }
            return matched
        }

        if (enabled) {
            if (p.isEmpty()) {
                if (previousThree.isNotEmpty() && previousThree != previousTwo) {
                    if (!addRecentContext(previousThree, 2600.0)) {
                        learnedNextWords[previousThree].orEmpty().forEach { (word, count) ->
                            add(word, 1200.0 + count.coerceAtMost(50) * 22.0, priority = 3, allowPersonalWords = true)
                        }
                    }
                }
                if (previousTwo.isNotEmpty()) {
                    if (!addRecentContext(previousTwo, 2400.0)) {
                        learnedNextWords[previousTwo].orEmpty().forEach { (word, count) ->
                            add(word, if (language == Lang.AR) 1000.0 + count.coerceAtMost(50) * 20.0 else 280.0 + count.coerceAtMost(50) * 8.0, priority = 3, allowPersonalWords = true)
                        }
                    }
                }
                if (previous.isNotEmpty() && previous != previousTwo) {
                    if (!addRecentContext(previous, 2200.0)) {
                        learnedNextWords[previous].orEmpty().forEach { (word, count) ->
                            add(word, if (language == Lang.AR) 950.0 + count.coerceAtMost(50) * 16.0 else 220.0 + count.coerceAtMost(50) * 6.0, priority = 3, allowPersonalWords = true)
                        }
                    }
                }
            } else {
                if (previousThree.isNotEmpty() && previousThree != previousTwo) {
                    if (!addRecentContext(previousThree, 4400.0)) {
                        learnedNextWords[previousThree].orEmpty().forEach { (word, count) ->
                            add(word, 1000.0 + count.coerceAtMost(50) * 20.0, priority = 3, allowPersonalWords = true)
                        }
                    }
                }
                if (!addRecentContext(previousTwo, 4200.0)) {
                    learnedNextWords[previousTwo].orEmpty().forEach { (word, count) ->
                        add(word, if (language == Lang.AR) 850.0 + count.coerceAtMost(50) * 18.0 else 70.0 + count.coerceAtMost(50) * 5.0, priority = 3, allowPersonalWords = true)
                    }
                }
                if (previous.isNotEmpty() && previous != previousTwo) {
                    if (!addRecentContext(previous, 4000.0)) {
                        learnedNextWords[previous].orEmpty().forEach { (word, count) ->
                        add(word, if (language == Lang.AR) 1100.0 + count.coerceAtMost(50) * 14.0 else 50.0 + count.coerceAtMost(50) * 4.0, priority = 3, allowPersonalWords = true)
                        }
                    }
                }
            }
        }

        if (language == Lang.AR && !sentenceStart) {
            val safeContext = corpusContext(beforeWord)
            for (n in safeContext.size downTo 1) {
                val candidates = corpusNextWords[safeContext.takeLast(n).joinToString(" ")] ?: continue
                val previousCorpusCount = corpusResultKeys.size
                candidates.asSequence()
                    .filterNot { it.trim().lowercase(Locale.ROOT) in suppressedCandidates }
                    .filter { startsWithSuggestionPrefix(it.trim().lowercase(Locale.ROOT), p, Lang.AR) }
                    .filter { isLearnableSuggestionWord(it, Lang.AR) }
                    .forEachIndexed { i, word ->
                        addCorpusCandidate(word, 1800.0 - i * 12.0, allowRepeat = true)
                    }
                if (corpusResultKeys.size > previousCorpusCount) break
            }
        }

        if (p.isEmpty()) {
            if (language == Lang.AR) {
                if (!sentenceStart && previousThree.isNotEmpty() && previousThree != previousTwo) {
                    nextWords[previousThree].orEmpty().forEachIndexed { i, word ->
                        add(word, 900.0 - 20 * i)
                    }
                }
                if (!sentenceStart && previousTwo.isNotEmpty()) {
                    nextWords[previousTwo].orEmpty().forEachIndexed { i, word ->
                        add(word, 800.0 - 20 * i)
                    }
                }
                val key = if (sentenceStart) "^" else previous
                nextWords[key].orEmpty().forEachIndexed { i, word ->
                    add(word, 700.0 - 18 * i)
                }
            } else if (sentenceStart) {
                nextWords["^"].orEmpty().forEachIndexed { i, word ->
                    add(word, 110.0 - 10.0 * i)
                }
            } else {
                for (startIndex in contextWords.indices.reversed()) {
                    val contextLength = contextWords.size - startIndex
                    val context = contextWords.subList(startIndex, contextWords.size).joinToString(" ")
                    nextWords[context].orEmpty().forEachIndexed { i, word ->
                        add(word, 900.0 + contextLength * 20.0 - 12.0 * i)
                    }
                }
            }
            val fallbackCount = if (language == Lang.AR) 16 else 12
            val fallbackThreshold = if (language == Lang.AR) 4 else 3
            if (scores.size < fallbackThreshold) words.take(fallbackCount).forEachIndexed { i, word -> add(word, 30.0 - i) }
        } else {
            corpusWords.asSequence()
                .filter { startsWithSuggestionPrefix(it, p, Lang.AR) }
                .filterNot { it.lowercase(Locale.ROOT) in suppressedCandidates }
                .forEachIndexed { index, word -> addCorpusCandidate(word, 120.0 - index * 0.001) }

            val novelCapacity = suggestionLimit
            if (language == Lang.AR && novelCapacity > 0) {
                arabicNovelWords?.candidatesForPrefix(
                    prefix = p,
                    maxCandidates = novelCapacity,
                    excludedWords = suppressedCandidates + corpusResultKeys,
                ).orEmpty().forEachIndexed { index, word ->
                    // Existing corpus words remain authoritative. Novel candidates
                    // fill only the remaining row after ranked personal/baseline items.
                    addNovelCandidate(word, 100.0 - index * 0.001)
                }
            }

            var matches = 0
            val maxMatches = if (language == Lang.AR) 64 else 40
            for ((index, word) in words.withIndex()) {
                if (startsWithSuggestionPrefix(word, p, language)) {
                    add(word, (50.0 - 3.5 * (kotlin.math.ln(index + 1.0) / kotlin.math.ln(2.0))).coerceAtLeast(3.0))
                    matches++
                    if (matches >= maxMatches) break
                }
            }
        }

        if (language == Lang.AR) {
            arabicDialectSuggestions.nextWords(contextWords, p, sentenceStart, dialectProfile).forEachIndexed { index, candidate ->
                add(candidate.text, 850.0 + candidate.score - index * 2.0)
            }
            if (!sentenceStart) {
                arabicDialectSuggestions.remainingPhrases(contextWords, acceptedDialectPrefixes, dialectProfile)
                    .forEach { candidate ->
                        val normalized = candidate.text.trim().lowercase(Locale.ROOT)
                        add(normalized, 3600.0 + candidate.score, priority = 2, allowArabicPhrase = true)
                        dialectRemainderKeys += normalized
                    }
            }
        }

        if (enabled) learned.forEach { (word, count) ->
            val normalized = word.lowercase(Locale.ROOT)
            if (startsWithSuggestionPrefix(normalized, p, language) && (p.isNotEmpty() || count >= 2)) {
                val prefixScore = if (language == Lang.AR) 2500.0 else 2500.0 + count.coerceAtMost(100) * 6.0
                add(normalized, if (p.isNotEmpty()) prefixScore else 1000.0 + count.coerceAtMost(100) * 6.0, priority = 3, allowPersonalWords = true)
            }
        }

        if (enabled && language == Lang.AR && p.isNotEmpty() && sentenceStart) {
            personalArabicPhrases.entries.sortedByDescending { it.value }.forEach { (phrase, count) ->
                add(phrase, 6000.0 + count.coerceAtMost(100) * 40.0, priority = 4, allowArabicPhrase = true, allowPersonalWords = true)
            }
        }

        val limit = suggestionLimit
        val sortedEntries = scores.entries.sortedWith(
            compareByDescending<Map.Entry<String, Double>> { priorities[it.key] ?: 0 }
                .thenByDescending { it.value },
        )
        val rankedEntries = (if (language == Lang.AR) {
            val recentEntries = sortedEntries.filter { it.key in recentContextKeys }
            val nonRecentEntries = sortedEntries.filter { it.key !in recentContextKeys }
            val favorites = personalArabicPhrases.keys.map { it.trim().lowercase(Locale.ROOT) }.toSet()
            val favoriteEntries = nonRecentEntries.filter { it.key in favorites }
            val ordinaryEntries = nonRecentEntries.filter { it.key !in favorites }
            val dialectRemainders = ordinaryEntries.filter { it.key in dialectRemainderKeys }
            if (dialectRemainders.isEmpty()) {
                recentEntries + favoriteEntries + ordinaryEntries
            } else {
                val alternatives = ordinaryEntries.filter { it.key !in dialectRemainderKeys }
                val alternativeSlots = (limit - recentEntries.size - favoriteEntries.size - 1).coerceAtLeast(0)
                val alternativeWords = alternatives.filter { ' ' !in it.key }.take(alternativeSlots)
                val remainingSlots = alternativeSlots - alternativeWords.size
                val alternativePhrases = alternatives.filter { ' ' in it.key }.take(remainingSlots)
                recentEntries + favoriteEntries + alternativeWords + alternativePhrases + dialectRemainders.take(1)
            }
        } else sortedEntries)
        val orderedEntries = if (language == Lang.AR && (corpusResultKeys.isNotEmpty() || novelResultKeys.isNotEmpty())) {
            val personalEntries = rankedEntries.filter { (priorities[it.key] ?: 0) >= 3 }.take(limit)
            val selectedPersonal = personalEntries.mapTo(linkedSetOf()) { it.key }
            val corpusEntries = rankedEntries
                .filter { it.key in corpusResultKeys && it.key !in selectedPersonal }
                .take(MAX_ARABIC_CORPUS_SUGGESTIONS)
            val selectedCorpus = corpusEntries.mapTo(linkedSetOf()) { it.key }
            val remainingNovelSlots = (limit - personalEntries.size - corpusEntries.size).coerceAtLeast(0)
            val novelEntries = rankedEntries
                .filter { it.key in novelResultKeys && it.key !in selectedPersonal && it.key !in selectedCorpus }
                .take(remainingNovelSlots)
            val selectedNovel = novelEntries.mapTo(linkedSetOf()) { it.key }
            personalEntries + corpusEntries + novelEntries + rankedEntries.filter {
                it.key !in selectedPersonal && it.key !in selectedCorpus && it.key !in selectedNovel
            }
        } else rankedEntries
        return orderedEntries.take(limit).map {
            format(SharedSuggestionPolicy.maskText(it.key), prefix, sentenceStart)
        }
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
    if (language != Lang.AR) return candidate.startsWith(prefix)
    return normalizeArabicSuggestionPrefix(candidate).startsWith(normalizeArabicSuggestionPrefix(prefix))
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
    val script = if (language == Lang.AR) Character.UnicodeScript.ARABIC else Character.UnicodeScript.LATIN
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
