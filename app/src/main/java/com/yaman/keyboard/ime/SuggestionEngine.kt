package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.PriorityQueue

/** Offline suggestions with language-matched bundled vocabulary and on-device learned words. */
class SuggestionEngine private constructor(
    private val englishWords: List<String>,
    englishNextWords: Map<String, List<String>>,
    private val arabicWords: List<String>,
    arabicNextWords: Map<String, List<String>>,
    arabicCorpusNextWords: Map<String, List<String>> = emptyMap(),
    private val arabicDialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty(),
    arabicCorpusWords: List<String> = emptyList(),
    private val arabicNovelWords: NovelArabicWordShardRepository? = null,
    @Volatile private var turkishWords: List<String> = emptyList(),
    @Volatile private var indonesianWords: List<String> = emptyList(),
    chinesePinyinRecords: List<ChinesePinyinRecord> = emptyList(),
    @Volatile private var koreanWords: List<String> = emptyList(),
    @Volatile private var japaneseReadingRecords: List<JapaneseReadingRecord> = emptyList(),
    @Volatile private var frenchWords: List<String> = emptyList(),
    @Volatile private var spanishWords: List<String> = emptyList(),
    @Volatile private var frenchDictionary: RomanceSuggestionDictionary? = null,
    @Volatile private var spanishDictionary: RomanceSuggestionDictionary? = null,
    @Volatile private var chinesePinyinPackDataAvailable: Boolean = chinesePinyinRecords.isNotEmpty(),
    prevalidatedOptionalWordLanguages: Set<Lang> = emptySet(),
) {
    // Build static corpus indexes once, while the IME loads this engine on its background executor.
    private val englishNextWordsByContext = indexDirectContextCandidates(englishNextWords, Lang.EN)
    private val arabicNextWordsByContext = indexDirectContextCandidates(arabicNextWords, Lang.AR)
    private val arabicCorpusNextWordsByContext = indexDirectContextCandidates(arabicCorpusNextWords, Lang.AR)
    private val englishWordsByPrefix = indexWordsByPrefix(englishWords, Lang.EN)
    private val arabicWordsByPrefix = indexWordsByPrefix(arabicWords, Lang.AR)
    private val arabicCorpusWordsByPrefix = indexWordsByPrefix(arabicCorpusWords, Lang.AR)
    @Volatile private var turkishWordsByPrefix = indexWordsByPrefix(
        turkishWords,
        Lang.TR,
        alreadyValidated = Lang.TR in prevalidatedOptionalWordLanguages,
    )
    @Volatile private var indonesianWordsByPrefix = indexWordsByPrefix(indonesianWords, Lang.ID)
    @Volatile private var koreanWordsByPrefix = indexWordsByPrefix(koreanWords, Lang.KO)
    @Volatile private var frenchWordsByPrefix = indexWordsByPrefix(frenchWords, Lang.FR)
    @Volatile private var spanishWordsByPrefix = indexWordsByPrefix(spanishWords, Lang.ES)
    @Volatile private var chinesePinyinIndex = chinesePinyinRecords.takeIf { it.isNotEmpty() }?.let(::ChinesePinyinIndex)
    @Volatile private var japaneseSuggestionIndex = japaneseReadingRecords.takeIf { it.isNotEmpty() }?.let(::JapaneseSuggestionIndex)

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
        maxSuggestions: Int = defaultSuggestionCount(language),
        suppressedCandidates: Set<String> = emptySet(),
        learnedSentenceStartNextWords: Map<String, Map<String, Int>> = emptyMap(),
        learnedRecentSentenceStartNextWords: Map<String, List<String>> = emptyMap(),
        learnedRecentWords: List<String> = emptyList(),
        personalChinesePinyinWords: List<String> = emptyList(),
    ): List<String> = suggestLanguage(
        prefix = prefix,
        beforeWord = beforeWord,
        learned = learned,
        enabled = enabled,
        learnedNextWords = learnedNextWords,
        learnedRecentNextWords = learnedRecentNextWords,
        learnedRecentWords = learnedRecentWords,
        language = language,
        dialectProfile = dialectProfile,
        limit = maxSuggestions.coerceIn(1, 7),
        suppressedCandidates = suppressedCandidates,
        personalChinesePinyinWords = personalChinesePinyinWords,
    )

    internal fun selectedChinesePinyinSyllable(word: String, input: String): ChinesePinyinSyllable? =
        chinesePinyinIndex?.selectedSyllableFor(word, input)

    internal fun isExactChinesePinyinSyllable(word: String, input: String): Boolean =
        chinesePinyinIndex?.isExactSingleSyllableMatch(word, input) == true

    internal fun suggestChinesePage(
        input: String,
        offset: Int,
        pageSize: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
        personalWords: List<String> = emptyList(),
    ): ChinesePinyinSuggestionPage = chinesePinyinIndex?.suggestPage(
        input = input,
        offset = offset,
        pageSize = pageSize,
        learned = learned,
        suppressedCandidates = suppressedCandidates,
        personalWords = personalWords,
    ) ?: ChinesePinyinSuggestionPage(emptyList(), false)

    internal fun chinesePinyinReadingForPrefix(word: String, input: String): List<ChinesePinyinSyllable>? =
        chinesePinyinIndex?.readingForPrefix(word, input)

    internal fun chinesePinyinFollowingSyllable(
        firstCharacter: String,
        firstSyllable: ChinesePinyinSyllable,
        nextCharacter: String,
    ): ChinesePinyinSyllable? = chinesePinyinIndex?.followingSyllable(firstCharacter, firstSyllable, nextCharacter)

    internal fun chinesePinyinMatchesSuggestion(word: String, input: String): Boolean =
        chinesePinyinIndex?.matchesSuggestionInput(word, input) == true

    internal fun japaneseReadingMatches(word: String, input: String): Boolean =
        japaneseSuggestionIndex?.matchesInput(word, input) == true

    internal fun suggestChineseFollowing(
        firstCharacter: String,
        firstSyllable: ChinesePinyinSyllable,
        learned: Map<String, Int> = emptyMap(),
        maxSuggestions: Int = 7,
        suppressedCandidates: Set<String> = emptySet(),
        personalWords: List<String> = emptyList(),
        preferredNext: ChinesePinyinNextChoice? = null,
    ): List<String> = chinesePinyinIndex?.suggestFollowing(
        firstCharacter = firstCharacter,
        firstSyllable = firstSyllable,
        maxSuggestions = maxSuggestions,
        learned = learned,
        suppressedCandidates = suppressedCandidates,
        personalWords = personalWords,
        preferredNext = preferredNext,
    ).orEmpty()

    internal fun hasOptionalLanguageSuggestions(language: Lang): Boolean = when (language) {
        Lang.TR -> turkishWords.isNotEmpty()
        Lang.ID -> indonesianWords.isNotEmpty()
        Lang.ZH -> chinesePinyinIndex != null && chinesePinyinPackDataAvailable
        Lang.KO -> koreanWords.isNotEmpty()
        Lang.JA -> japaneseSuggestionIndex != null
        Lang.FR -> frenchDictionary != null || frenchWords.isNotEmpty()
        Lang.ES -> spanishDictionary != null || spanishWords.isNotEmpty()
        else -> false
    }

    /** Installs already-built optional indexes while retaining this engine's full Arabic corpus. */
    @Synchronized
    internal fun installOptionalLanguageSuggestionsFrom(
        source: SuggestionEngine,
        languageIds: Set<String> = setOf(Lang.TR.id, Lang.ID.id, Lang.ZH.id, Lang.KO.id, Lang.JA.id, Lang.FR.id, Lang.ES.id),
    ) {
        if (Lang.TR.id in languageIds) {
            turkishWords = source.turkishWords
            turkishWordsByPrefix = source.turkishWordsByPrefix
        }
        if (Lang.ID.id in languageIds) {
            indonesianWords = source.indonesianWords
            indonesianWordsByPrefix = source.indonesianWordsByPrefix
        }
        if (Lang.ZH.id in languageIds) {
            chinesePinyinIndex = source.chinesePinyinIndex
            chinesePinyinPackDataAvailable = source.chinesePinyinPackDataAvailable
        }
        if (Lang.KO.id in languageIds) {
            koreanWords = source.koreanWords
            koreanWordsByPrefix = source.koreanWordsByPrefix
        }
        if (Lang.JA.id in languageIds) {
            japaneseReadingRecords = source.japaneseReadingRecords
            japaneseSuggestionIndex = source.japaneseSuggestionIndex
        }
        if (Lang.FR.id in languageIds) {
            frenchWords = source.frenchWords
            frenchWordsByPrefix = source.frenchWordsByPrefix
            frenchDictionary = source.frenchDictionary
        }
        if (Lang.ES.id in languageIds) {
            spanishWords = source.spanishWords
            spanishWordsByPrefix = source.spanishWordsByPrefix
            spanishDictionary = source.spanishDictionary
        }
    }

    private fun suggestLanguage(
        prefix: String,
        beforeWord: String,
        learned: Map<String, Int>,
        enabled: Boolean,
        learnedNextWords: Map<String, Map<String, Int>>,
        learnedRecentNextWords: Map<String, List<String>>,
        learnedRecentWords: List<String>,
        language: Lang,
        dialectProfile: Map<String, Int>,
        limit: Int,
        suppressedCandidates: Set<String>,
        personalChinesePinyinWords: List<String>,
    ): List<String> {
        if (language == Lang.ZH && prefix.isNotEmpty()) return chinesePinyinIndex?.suggest(
            input = prefix,
            maxSuggestions = limit,
            learned = if (enabled) learned else emptyMap(),
            suppressedCandidates = suppressedCandidates,
            personalWords = if (enabled) personalChinesePinyinWords else emptyList(),
        ).orEmpty()
        if (language == Lang.JA && prefix.isNotEmpty()) return japaneseSuggestionIndex?.suggest(
            input = prefix,
            maxSuggestions = limit,
            learned = if (enabled) learned else emptyMap(),
            suppressedCandidates = suppressedCandidates,
        ).orEmpty().map(SharedSuggestionPolicy::maskText)
        val prefixKey = normalizeSuggestionText(prefix, language)
        val contextWords = suggestionContextWords(beforeWord, language)
        val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), language) }
        val ordered = linkedMapOf<String, String>()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val typedContext = contextWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val personalRecent = buildList {
            addAll(learnedRecentWords)
            addAll(learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty())
        }.distinctBy { suggestionIdentityKey(it, language) }
        val staticNextByContext = when (language) {
            Lang.AR -> arabicNextWordsByContext
            Lang.EN -> englishNextWordsByContext
            Lang.TR -> emptyMap()
            Lang.ID -> emptyMap()
            Lang.ZH -> emptyMap()
            Lang.KO -> emptyMap()
            Lang.JA -> emptyMap()
            Lang.FR -> emptyMap()
            Lang.ES -> emptyMap()
        }
        val dictionaryWords = when (language) {
            Lang.AR -> arabicWords
            Lang.EN -> englishWords
            Lang.TR -> turkishWords
            Lang.ID -> indonesianWords
            Lang.ZH -> initialOptionalWords(language)
            Lang.KO -> koreanWords
            Lang.JA -> initialOptionalWords(language)
            Lang.FR -> frenchWords
            Lang.ES -> spanishWords
        }
        val dictionaryIndex = when (language) {
            Lang.AR -> arabicWordsByPrefix
            Lang.EN -> englishWordsByPrefix
            Lang.TR -> turkishWordsByPrefix
            Lang.ID -> indonesianWordsByPrefix
            Lang.ZH -> emptyMap()
            Lang.KO -> koreanWordsByPrefix
            Lang.JA -> emptyMap()
            Lang.FR -> frenchWordsByPrefix
            Lang.ES -> spanishWordsByPrefix
        }

        fun add(
            candidateText: String,
            personal: Boolean = false,
            directContinuation: Boolean = false,
        ): Boolean {
            val candidate = candidateText.trim()
            if (!isLearnableSuggestionWord(candidate, language)) return false
            if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(candidate)) return false
            val identity = suggestionIdentityKey(candidate, language)
            if ((prefixKey.isNotEmpty() && !identity.startsWith(prefixKey)) || identity in suppressed) return false
            if (directContinuation && identity == previousContextKey) return false
            if (prefixKey.isNotEmpty() && identity == prefixKey) return false
            if (!directContinuation && identity in typedContext) return false
            if (!personal && SharedSuggestionPolicy.containsBlockedWord(candidate)) return false
            if (identity in ordered) return false
            ordered[identity] = candidate
            return true
        }

        fun addAll(
            candidates: Iterable<String>,
            personal: Boolean = false,
            directContinuation: Boolean = false,
        ) {
            for (candidate in candidates) {
                if (ordered.size >= limit) return
                add(candidate, personal, directContinuation)
            }
        }

        fun countRankedDirectWords(): List<String> {
            val counts = previousContextKey?.let { learnedNextWords[it] }.orEmpty()
            if (counts.isEmpty()) return emptyList()
            data class RankedWord(val key: String, val count: Int, val sourceOrder: Int)
            val worstFirst = compareBy<RankedWord> { it.count }.thenByDescending { it.sourceOrder }
            val bestByIdentity = linkedMapOf<String, RankedWord>()
            counts.entries.forEachIndexed { sourceOrder, (key, count) ->
                if (!isLearnableSuggestionWord(key, language)) return@forEachIndexed
                val identity = suggestionIdentityKey(key, language)
                if ((prefixKey.isNotEmpty() && !identity.startsWith(prefixKey)) ||
                    identity in suppressed || identity == previousContextKey || identity == prefixKey || identity in ordered
                ) return@forEachIndexed
                val existing = bestByIdentity[identity]
                if (existing == null || count > existing.count) {
                    bestByIdentity[identity] = RankedWord(key, count, sourceOrder)
                }
            }
            val top = PriorityQueue<RankedWord>(limit.coerceAtLeast(1), worstFirst)
            bestByIdentity.values.forEach { candidate ->
                if (top.size < limit) top.add(candidate)
                else if (worstFirst.compare(candidate, top.peek()) > 0) {
                    top.poll()
                    top.add(candidate)
                }
            }
            return top.toList().sortedWith(compareByDescending<RankedWord> { it.count }.thenBy { it.sourceOrder })
                .map(RankedWord::key)
        }

        var corpusSlots = 0
        fun addCorpusDirect(candidates: Iterable<String>) {
            if (language != Lang.AR) return
            for (candidate in candidates) {
                if (ordered.size >= limit || corpusSlots >= MAX_ARABIC_CORPUS_SUGGESTIONS) return
                if (add(candidate, directContinuation = true)) corpusSlots++
            }
        }

        // Only the immediately preceding word is a contextual key. Phrase/suffix scans are
        // intentionally avoided so later words in a learned sentence cannot jump the queue.
        if (enabled && previousContextKey != null) {
            addAll(
                learnedRecentNextWords[previousContextKey].orEmpty(),
                personal = true,
                directContinuation = true,
            )
            addAll(countRankedDirectWords(), personal = true, directContinuation = true)
        }

        if (previousContextKey != null) {
            addCorpusDirect(arabicCorpusNextWordsByContext[previousContextKey].orEmpty())
            addAll(staticNextByContext[previousContextKey].orEmpty(), directContinuation = true)
            if (language == Lang.AR && ordered.size < limit) {
                addAll(
                    arabicDialectSuggestions.nextWords(
                        contextWords = listOf(contextWords.last()),
                        prefix = prefix,
                        sentenceStart = false,
                        dialectProfile = dialectProfile,
                    ).map { it.text },
                    directContinuation = true,
                )
            }
        } else if (contextWords.isEmpty() && prefixKey.isEmpty()) {
            // At a sentence start with no typed prefix, show only common bundled candidates.
            addCorpusDirect(arabicCorpusNextWordsByContext["^"].orEmpty())
            addAll(staticNextByContext["^"].orEmpty())
        }

        // Personal completions are a prefix tier, never a global filler after a completed word.
        if (enabled && prefixKey.isNotEmpty() && ordered.size < limit) {
            addAll(personalRecent, personal = true)
            if (ordered.size < limit) addAll(learned.keys.toList().asReversed(), personal = true)
        }

        // Dialect seeds are also one-word prefix completions, never stored phrase remainders.
        if (language == Lang.AR && previousContextKey == null && prefixKey.isNotEmpty() && ordered.size < limit) {
            addAll(
                arabicDialectSuggestions.nextWords(
                    contextWords = emptyList(),
                    prefix = prefix,
                    sentenceStart = true,
                    dialectProfile = dialectProfile,
                ).map { it.text },
            )
        }

        if (language == Lang.AR && prefixKey.isNotEmpty() && ordered.size < limit) {
            for (word in wordsForPrefix(emptyList(), arabicCorpusWordsByPrefix, prefixKey, Lang.AR)) {
                if (ordered.size >= limit || corpusSlots >= MAX_ARABIC_CORPUS_SUGGESTIONS) break
                if (add(word)) corpusSlots++
            }
            if (ordered.size < limit) {
                val excluded = suppressedCandidates + ordered.values + contextWords
                arabicNovelWords?.candidatesForPrefix(
                    prefix = prefix,
                    maxCandidates = maxOf((limit - ordered.size) * 4, 8),
                    excludedWords = excluded,
                ).orEmpty().forEach { if (ordered.size < limit) add(it) }
            }
        }

        // Direct continuations and prefix-matched personal words keep their ranks; the
        // dictionary only fills any remaining slots, including after a completed word.
        if (ordered.size < limit) {
            val dictionaryLimit = maxOf(64, (limit - ordered.size) * 16)
            val indexedDictionary = when (language) {
                Lang.FR -> frenchDictionary?.candidatesForPrefix(prefixKey, dictionaryLimit)
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                Lang.ES -> spanishDictionary?.candidatesForPrefix(prefixKey, dictionaryLimit)
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                else -> wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
            }
            addAll(indexedDictionary)
        }
        // A few common words make the empty-prefix row useful even while an optional pack's
        // full index is still being built. They go through the same context and safety filters.
        if (prefixKey.isEmpty() && ordered.size < limit) addAll(initialOptionalWords(language))

        val sentenceStart = contextWords.isEmpty()
        return ordered.values.take(limit).map { format(SharedSuggestionPolicy.maskText(it), prefix, sentenceStart, language) }
    }

    private fun format(word: String, prefix: String, sentenceStart: Boolean, language: Lang): String {
        val locale = language.locale
        if (language == Lang.EN && (word == "i" || word.startsWith("i'"))) {
            return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
        if (prefix.isNotEmpty()) {
            if (prefix.length > 1 && prefix == prefix.uppercase(locale)) return word.uppercase(locale)
            if (prefix[0].isUpperCase()) return word.replaceFirstChar { it.titlecase(locale) }
        } else if (sentenceStart) return word.replaceFirstChar { it.titlecase(locale) }
        return word
    }

    companion object {
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        // Three-character buckets keep longer-prefix searches selective without copying buckets.
        private const val MAX_PREFIX_INDEX_LENGTH = 3

        private val commonChinesePinyinRecords = listOf(
            ChinesePinyinRecord("你", "ni3"), ChinesePinyinRecord("我", "wo3"),
            ChinesePinyinRecord("他", "ta1"), ChinesePinyinRecord("是", "shi4"),
            ChinesePinyinRecord("好", "hao3"), ChinesePinyinRecord("的", "de5"),
            ChinesePinyinRecord("有", "you3"), ChinesePinyinRecord("不", "bu4"),
            ChinesePinyinRecord("你们", "ni3 men5"), ChinesePinyinRecord("我们", "wo3 men5"),
        )

        private val initialJapaneseReadings = listOf(
            JapaneseReadingRecord("こんにちは", "こんにちは"), JapaneseReadingRecord("わたし", "私"),
            JapaneseReadingRecord("あなた", "あなた"), JapaneseReadingRecord("はい", "はい"),
            JapaneseReadingRecord("ありがとう", "ありがとう"), JapaneseReadingRecord("きょう", "今日"),
            JapaneseReadingRecord("これ", "これ"), JapaneseReadingRecord("にほん", "日本"),
            JapaneseReadingRecord("ここ", "ここ"), JapaneseReadingRecord("こんや", "今夜"),
            JapaneseReadingRecord("こんしゅう", "今週"), JapaneseReadingRecord("こんげつ", "今月"),
            JapaneseReadingRecord("ことし", "今年"), JapaneseReadingRecord("こうえん", "公園"),
        )

        private fun initialOptionalWords(language: Lang): List<String> = when (language) {
            Lang.TR -> listOf(
                "merhaba", "ben", "sen", "evet", "hayır", "nasılsın", "lütfen", "tamam",
                "merak", "merkez", "mavi", "mutlu", "mümkün", "müzik", "mahalle", "makine", "millet", "mutluluk",
                "ama", "adam", "ad", "almak", "açık", "aile", "zaman", "zor",
            )
            Lang.ID -> listOf(
                "saya", "kamu", "yang", "dan", "tidak", "ini", "apa", "bisa",
                "makan", "makanan", "malam", "main", "mata", "mereka", "mau", "mudah",
                "ada", "akan", "aku", "anak", "air", "atau", "orang", "rumah",
            )
            Lang.ZH -> listOf("你", "我", "他", "是", "好", "的", "有", "不", "啊", "爱", "安")
            Lang.KO -> listOf(
                "안녕하세요", "저", "우리", "네", "감사합니다", "좋아요", "오늘", "사랑",
                "안녕", "안내", "안전", "안심", "안경", "가다", "고맙습니다", "학교",
            )
            Lang.JA -> listOf("こんにちは", "私", "あなた", "はい", "ありがとう", "今日", "これ", "日本", "あ", "あい", "青")
            Lang.FR -> listOf(
                "bonjour", "je", "vous", "oui", "merci", "comment", "bien", "aujourd'hui",
                "bon", "bonsoir", "beaucoup", "bienvenue", "aimer", "avec", "avoir", "aller",
                "beau", "bonheur",
            )
            Lang.ES -> listOf(
                "hola", "yo", "usted", "sí", "gracias", "cómo", "bien", "hoy",
                "hacer", "hasta", "hablar", "hombre", "año", "agua", "amigo", "ahora",
                "hermano", "hora",
            )
            else -> emptyList()
        }

        private val initialOptionalSuggestionEngine: SuggestionEngine by lazy {
            SuggestionEngine(
                englishWords = emptyList(),
                englishNextWords = emptyMap(),
                arabicWords = emptyList(),
                arabicNextWords = emptyMap(),
                turkishWords = initialOptionalWords(Lang.TR),
                indonesianWords = initialOptionalWords(Lang.ID),
                chinesePinyinRecords = commonChinesePinyinRecords + listOf(
                    ChinesePinyinRecord("啊", "a1"), ChinesePinyinRecord("爱", "ai4"),
                    ChinesePinyinRecord("安", "an1"),
                    ChinesePinyinRecord("泥", "ni2"), ChinesePinyinRecord("拟", "ni3"),
                    ChinesePinyinRecord("尼", "ni2"), ChinesePinyinRecord("妮", "ni1"),
                    ChinesePinyinRecord("逆", "ni4"), ChinesePinyinRecord("倪", "ni2"),
                ),
                koreanWords = initialOptionalWords(Lang.KO),
                japaneseReadingRecords = initialJapaneseReadings,
                frenchWords = initialOptionalWords(Lang.FR),
                spanishWords = initialOptionalWords(Lang.ES),
            )
        }

        internal fun initialOptionalSuggestions(language: Lang, maxSuggestions: Int = 4): List<String> =
            initialOptionalWords(language).take(maxSuggestions.coerceIn(0, 7))

        internal fun initialOptionalCandidatePool(language: Lang): List<String> = initialOptionalWords(language)

        private fun includeCommonChinesePinyinRecords(
            bundled: List<ChinesePinyinRecord>,
        ): List<ChinesePinyinRecord> {
            if (bundled.isEmpty()) return commonChinesePinyinRecords
            val missingCommon = commonChinesePinyinRecords.filterNot { common ->
                bundled.any { it.word == common.word && it.pinyin == common.pinyin }
            }
            return if (missingCommon.isEmpty()) bundled else bundled + missingCommon
        }

        internal fun initialOptionalSuggestionsForPrefix(
            language: Lang,
            prefix: String,
            maxSuggestions: Int,
        ): List<String> = initialOptionalSuggestionEngine.suggest(
            prefix = prefix,
            beforeWord = "",
            enabled = false,
            language = language,
            maxSuggestions = maxSuggestions,
        )

        internal fun initialOptionalCandidateMatches(language: Lang, candidate: String, prefix: String): Boolean = when (language) {
            Lang.ZH -> initialOptionalSuggestionEngine.chinesePinyinMatchesSuggestion(candidate, prefix)
            Lang.JA -> initialOptionalSuggestionEngine.japaneseReadingMatches(candidate, prefix)
            else -> normalizeSuggestionText(candidate, language).startsWith(normalizeSuggestionText(prefix, language))
        }

        internal fun isExactInitialChineseSyllable(candidate: String, prefix: String): Boolean =
            initialOptionalSuggestionEngine.isExactChinesePinyinSyllable(candidate, prefix)

        internal fun forLanguage(
            language: Lang,
            enabledLanguageIds: Set<String>,
            currentEngine: SuggestionEngine?,
        ): SuggestionEngine? {
            if (!KeyboardLanguagePolicy.isEnabled(language.id, enabledLanguageIds)) return null
            if (language == Lang.EN || language == Lang.AR) return currentEngine
            if (currentEngine?.hasOptionalLanguageSuggestions(language) == true) return currentEngine
            return null
        }

        fun load(context: Context): SuggestionEngine = load(context, ArabicDialectSuggestions.load(context))

        /** Load the actual active language dictionaries before the full Arabic context indexes. */
        internal fun loadInitialWarmup(
            context: Context,
            enabledLanguageIds: Set<String> = emptySet(),
        ): SuggestionEngine {
            // Match English: every bundled language is ready before the user changes the switcher.
            val preloadLanguageIds = enabledLanguageIds + LanguagePackActivationPolicy.optionalLanguageIds
            // This generated, checked-in list is validated by its pack builder; readWords still
            // applies the blocked-word filter before the index trusts its lowercase entries.
            val turkishWords = if (Lang.TR.id in preloadLanguageIds) {
                readWords(context, "suggestion_words_tr.txt", emptyList())
            } else emptyList()
            val indonesianWords = if (Lang.ID.id in preloadLanguageIds) mergeLanguageSuggestionWords(
                language = Lang.ID,
                bundledWords = readWords(context, "suggestion_words_id.txt", emptyList()),
                installedWords = emptyList(),
            ) else emptyList()
            val bundledChinesePinyinRecords = if (Lang.ZH.id in preloadLanguageIds) {
                ChineseLanguagePackManager.readBundledPinyin(context)
            } else emptyList()
            val chinesePinyinRecords = includeCommonChinesePinyinRecords(bundledChinesePinyinRecords)
            val koreanWords = if (Lang.KO.id in preloadLanguageIds) {
                KoreanLanguagePackManager.readBundledSuggestions(context)
            } else emptyList()
            val japaneseReadings = if (Lang.JA.id in preloadLanguageIds) {
                JapaneseLanguagePackManager.readBundledReadings(context)
            } else emptyList()
            val frenchDictionary = if (Lang.FR.id in preloadLanguageIds) {
                RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.FR)
            } else null
            val spanishDictionary = if (Lang.ES.id in preloadLanguageIds) {
                RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.ES)
            } else null
            return SuggestionEngine(
                englishWords = readWords(context, "suggestion_words.txt", listOf("the", "to", "and", "of", "a", "in", "i", "is", "for", "that", "you", "it")),
                englishNextWords = readNextWords(context, "next_words.json"),
                arabicWords = readWords(
                    context,
                    "suggestion_words_ar.txt",
                    listOf("أنا", "هو", "هي", "نحن", "هذا", "هذه", "كيف", "ماذا", "هل", "من", "نعم", "لا"),
                ).filter { isSuggestionLanguageText(it, Lang.AR) },
                arabicNextWords = readNextWords(context, "next_words_ar.json"),
                turkishWords = turkishWords,
                indonesianWords = indonesianWords,
                chinesePinyinRecords = chinesePinyinRecords,
                koreanWords = koreanWords,
                japaneseReadingRecords = japaneseReadings,
                frenchDictionary = frenchDictionary,
                spanishDictionary = spanishDictionary,
                chinesePinyinPackDataAvailable = bundledChinesePinyinRecords.isNotEmpty(),
                prevalidatedOptionalWordLanguages = if (Lang.TR.id in preloadLanguageIds) setOf(Lang.TR) else emptySet(),
            )
        }

        internal fun load(
            context: Context,
            arabicDialectSuggestions: ArabicDialectSuggestions,
            enabledLanguageIds: Set<String> = emptySet(),
            optionalSuggestionSource: SuggestionEngine? = null,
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
            val optionalLanguageIds = LanguagePackActivationPolicy.optionalLanguageIds.toSet()
            // Keep disabled packs resident in the engine; enabledLanguageIds controls visibility only.
            val requiredOptionalIds = optionalLanguageIds + enabledLanguageIds.intersect(optionalLanguageIds)
            val reusableOptionalIds = optionalLanguageIds.filterTo(linkedSetOf()) { id ->
                optionalSuggestionSource?.hasOptionalLanguageSuggestions(Lang.fromId(id)) == true
            }
            val missingOptionalIds = requiredOptionalIds - reusableOptionalIds
            val turkishWords = if (Lang.TR.id in missingOptionalIds) {
                readWords(context, "suggestion_words_tr.txt", emptyList())
            } else emptyList()
            val indonesianWords = if (Lang.ID.id in missingOptionalIds) mergeLanguageSuggestionWords(
                language = Lang.ID,
                bundledWords = readWords(context, "suggestion_words_id.txt", emptyList()),
                installedWords = emptyList(),
            ) else emptyList()
            val bundledChinesePinyinRecords = if (Lang.ZH.id in missingOptionalIds) {
                ChineseLanguagePackManager.readBundledPinyin(context)
            } else emptyList()
            val chinesePinyinRecords = includeCommonChinesePinyinRecords(bundledChinesePinyinRecords)
            val koreanWords = if (Lang.KO.id in missingOptionalIds) mergeLanguageSuggestionWords(
                language = Lang.KO,
                bundledWords = KoreanLanguagePackManager.readBundledSuggestions(context),
                installedWords = emptyList(),
            ) else emptyList()
            val japaneseReadings = if (Lang.JA.id in missingOptionalIds) {
                JapaneseLanguagePackManager.readBundledReadings(context)
            } else emptyList()
            val frenchDictionary = if (Lang.FR.id in missingOptionalIds) {
                RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.FR)
            } else null
            val spanishDictionary = if (Lang.ES.id in missingOptionalIds) {
                RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.ES)
            } else null
            val engine = SuggestionEngine(
                englishWords,
                englishNext,
                arabicWords,
                arabicNext,
                corpusNext,
                arabicDialectSuggestions,
                arabicCorpusWords,
                NovelArabicWordShardRepository { asset -> context.assets.open(asset) },
                turkishWords,
                indonesianWords,
                chinesePinyinRecords,
                koreanWords,
                japaneseReadings,
                frenchDictionary = frenchDictionary,
                spanishDictionary = spanishDictionary,
                chinesePinyinPackDataAvailable = bundledChinesePinyinRecords.isNotEmpty(),
                prevalidatedOptionalWordLanguages = if (Lang.TR.id in missingOptionalIds) setOf(Lang.TR) else emptySet(),
            )
            if (optionalSuggestionSource != null && reusableOptionalIds.isNotEmpty()) {
                engine.installOptionalLanguageSuggestionsFrom(optionalSuggestionSource, reusableOptionalIds)
            }
            return engine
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
            arabicWords: List<String> = listOf("أنا", "أريد", "أحتاج", "أحب", "أذهب", "أدرس", "أعمل", "بخير", "اليوم", "هذا", "هذه", "كيف", "ماذا", "هل", "نعم", "لا"),
            arabicNextWords: Map<String, List<String>> = mapOf(
                "^" to listOf("أنا", "هذا", "هذه", "كيف", "ماذا"),
                "أنا" to listOf("بخير", "أريد", "أحب", "أحتاج", "أعمل"),
                "شكرا لك" to listOf("جزيلا", "كثيرا", "على", "يا"),
            ),
            turkishWords: List<String> = emptyList(),
            indonesianWords: List<String> = emptyList(),
            chinesePinyinRecords: List<ChinesePinyinRecord> = emptyList(),
            koreanWords: List<String> = emptyList(),
            japaneseReadingRecords: List<JapaneseReadingRecord> = emptyList(),
            frenchWords: List<String> = emptyList(),
            spanishWords: List<String> = emptyList(),
            frenchDictionary: RomanceSuggestionDictionary? = null,
            spanishDictionary: RomanceSuggestionDictionary? = null,
        ) = SuggestionEngine(
            englishWords,
            englishNextWords,
            arabicWords,
            arabicNextWords,
            corpusNextWords,
            dialectSuggestions,
            arabicCorpusWords,
            novelArabicWords,
            turkishWords,
            indonesianWords,
            chinesePinyinRecords,
            koreanWords,
            japaneseReadingRecords,
            frenchWords = frenchWords,
            spanishWords = spanishWords,
            frenchDictionary = frenchDictionary,
            spanishDictionary = spanishDictionary,
        )

        private fun indexDirectContextCandidates(
            source: Map<String, List<String>>,
            language: Lang,
        ): Map<String, List<String>> {
            val indexed = linkedMapOf<String, MutableList<String>>()
            source.entries.sortedBy { entry ->
                val trimmed = entry.key.trim()
                if (trimmed == "^") 0 else trimmed.split(Regex("\\s+")).size
            }.forEach { (rawContext, candidates) ->
                val trimmed = rawContext.trim()
                val key = if (trimmed == "^") "^" else {
                    val previousWord = trimmed.split(Regex("\\s+")).lastOrNull().orEmpty()
                    contextKey(listOf(previousWord), language)
                }
                if (key.isNotBlank()) indexed.getOrPut(key) { mutableListOf() }.addAll(candidates)
            }
            return indexed.mapValues { (_, candidates) -> candidates.toList() }
        }

        private fun indexWordsByPrefix(
            words: List<String>,
            language: Lang,
            alreadyValidated: Boolean = false,
        ): Map<String, List<String>> {
            val indexed = HashMap<String, MutableList<String>>(minOf(32_768, words.size * 2).coerceAtLeast(16))
            words.forEach { word ->
                if (!alreadyValidated && !isLearnableSuggestionWord(word, language)) return@forEach
                val identity = if (alreadyValidated) word else suggestionIdentityKey(word, language)
                for (length in 1..minOf(MAX_PREFIX_INDEX_LENGTH, identity.length)) {
                    indexed.getOrPut(identity.take(length)) { mutableListOf() }.add(word)
                }
            }
            // The buckets are now private read-only views. Avoid copying every reference into
            // another list while the large bundled dictionaries and their indexes coexist.
            return indexed
        }

        private fun wordsForPrefix(
            words: List<String>,
            index: Map<String, List<String>>,
            prefix: String,
            language: Lang,
        ): Iterable<String> {
            if (prefix.isEmpty()) return words
            val indexedPrefix = prefix.take(minOf(MAX_PREFIX_INDEX_LENGTH, prefix.length))
            return index[indexedPrefix].orEmpty().asSequence()
                .filter { suggestionIdentityKey(it, language).startsWith(prefix) }
                .asIterable()
        }
    }
}

internal fun corpusContext(text: String): List<String> {
    val cleaned = text.replace(Regex("\\[[^]]*]"), " ").replace(Regex("\\([^)]*\\)"), " ")
        .split(Regex("[.!?؟۔\\n]+")).lastOrNull().orEmpty()
    val tokens = Regex("[\\p{L}\\p{M}\\d]+(?:['’][\\p{L}\\p{M}]+)*").findAll(cleaned).map { it.value }.toList()
    val lastBarrier = tokens.indexOfLast { !isSuggestionLanguageText(it, Lang.AR) }
    return tokens.drop(lastBarrier + 1).filter { isSuggestionLanguageText(it, Lang.AR) }
        .map { it.lowercase(Locale.ROOT) }.takeLast(24)
}

private const val MAX_ARABIC_CORPUS_SUGGESTIONS = 7

private fun startsWithSuggestionPrefix(candidate: String, prefix: String, language: Lang): Boolean {
    if (prefix.isEmpty()) return true
    return normalizeSuggestionText(candidate, language).startsWith(normalizeSuggestionText(prefix, language))
}

internal fun normalizeSuggestionText(text: String, language: Lang): String {
    if (language == Lang.AR) return normalizeArabicSuggestionPrefix(text)
    if (language == Lang.TR) return text.lowercase(language.locale)
    if (language == Lang.KO) return normalizeKoreanSuggestionText(text)
    val lower = if (language == Lang.ES) {
        Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace("ñ", "\uE000")
    } else text.lowercase(Locale.ROOT)
    val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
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

private val KOREAN_COMPATIBILITY_INITIALS = mapOf(
    'ㄱ' to 'ᄀ', 'ㄲ' to 'ᄁ', 'ㄴ' to 'ᄂ', 'ㄷ' to 'ᄃ', 'ㄸ' to 'ᄄ', 'ㄹ' to 'ᄅ',
    'ㅁ' to 'ᄆ', 'ㅂ' to 'ᄇ', 'ㅃ' to 'ᄈ', 'ㅅ' to 'ᄉ', 'ㅆ' to 'ᄊ', 'ㅇ' to 'ᄋ',
    'ㅈ' to 'ᄌ', 'ㅉ' to 'ᄍ', 'ㅊ' to 'ᄎ', 'ㅋ' to 'ᄏ', 'ㅌ' to 'ᄐ', 'ㅍ' to 'ᄑ', 'ㅎ' to 'ᄒ',
)
private val KOREAN_COMPATIBILITY_VOWELS = mapOf(
    'ㅏ' to 'ᅡ', 'ㅐ' to 'ᅢ', 'ㅑ' to 'ᅣ', 'ㅒ' to 'ᅤ', 'ㅓ' to 'ᅥ', 'ㅔ' to 'ᅦ',
    'ㅕ' to 'ᅧ', 'ㅖ' to 'ᅨ', 'ㅗ' to 'ᅩ', 'ㅘ' to 'ᅪ', 'ㅙ' to 'ᅫ', 'ㅚ' to 'ᅬ',
    'ㅛ' to 'ᅭ', 'ㅜ' to 'ᅮ', 'ㅝ' to 'ᅯ', 'ㅞ' to 'ᅰ', 'ㅟ' to 'ᅱ', 'ㅠ' to 'ᅲ',
    'ㅡ' to 'ᅳ', 'ㅢ' to 'ᅴ', 'ㅣ' to 'ᅵ',
)

internal fun normalizeKoreanSuggestionText(text: String): String = buildString {
    Normalizer.normalize(text, Normalizer.Form.NFD).forEach { char ->
        append(KOREAN_COMPATIBILITY_INITIALS[char] ?: KOREAN_COMPATIBILITY_VOWELS[char] ?: char)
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
    if (language == Lang.JA) return JapaneseScriptPolicy.isJapaneseWord(text)
    if (language == Lang.ZH) {
        var offset = 0
        var hasHan = false
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            if (!Character.isLetter(codePoint) || Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.HAN) return false
            hasHan = true
            offset += Character.charCount(codePoint)
        }
        return hasHan
    }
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
            char == '-' && language == Lang.ID -> Unit
            char in "‐‑-" && language in setOf(Lang.FR, Lang.ES) -> Unit
            else -> return false
        }
    }
    return hasLetter
}

private val LEARNABLE_WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
internal val INDONESIAN_WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}]*(?:[-'][\\p{L}][\\p{L}\\p{M}]*)*")
internal val ROMANCE_WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}]*(?:['’‐‑-][\\p{L}][\\p{L}\\p{M}]*)*")

internal fun languageWordRegex(language: Lang): Regex =
    when (language) {
        Lang.ID -> INDONESIAN_WORD_REGEX
        Lang.FR, Lang.ES -> ROMANCE_WORD_REGEX
        else -> LEARNABLE_WORD_REGEX
    }

internal fun isLearnableSuggestionWord(text: String, language: Lang): Boolean {
    if (language == Lang.JA) {
        val word = text.trim()
        return word.codePointCount(0, word.length) in 1..40 && JapaneseScriptPolicy.isJapaneseWord(word)
    }
    val word = text.trim().lowercase(language.locale)
    return languageWordRegex(language).matches(word) &&
        word.codePointCount(0, word.length) in 1..40 &&
        isSuggestionLanguageText(word, language)
}

internal fun mergeLanguageSuggestionWords(
    language: Lang,
    bundledWords: List<String>,
    installedWords: List<String>,
): List<String> {
    val seen = hashSetOf<String>()
    return sequenceOf(installedWords.asSequence(), bundledWords.asSequence()).flatten()
        .map { it.trim() }
        .filter { it.isNotEmpty() && isLearnableSuggestionWord(it, language) }
        .filterNot(SharedSuggestionPolicy::containsBlockedWord)
        .filter { seen.add(suggestionIdentityKey(it, language)) }
        .toList()
}

private val SUGGESTION_CANDIDATE_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*(?:\\s+[\\p{L}][\\p{L}\\p{M}'’]*){0,3}")

internal fun isSuggestionLanguageCandidate(text: String, language: Lang): Boolean {
    val candidate = text.trim()
    if (language == Lang.ID) return isLearnableSuggestionWord(candidate, language)
    if (language == Lang.FR || language == Lang.ES) return isLearnableSuggestionWord(candidate, language)
    return SUGGESTION_CANDIDATE_REGEX.matches(candidate) &&
        candidate.split(Regex("\\s+")).all { isSuggestionLanguageText(it, language) }
}

internal fun isSuggestionCandidateForLanguage(text: String, language: Lang): Boolean =
    if (language == Lang.AR) isSuggestionLanguageCandidate(text, language) else isLearnableSuggestionWord(text, language)
