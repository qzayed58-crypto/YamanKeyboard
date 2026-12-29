package com.yaman.keyboard.ime

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale
import java.util.PriorityQueue

// حد بحث الإضافة عند كل حرف: عشرون مرشحة تُفحص، وسبع تُعرض.
// المتعلم والسياق خارج هذا الحد ولهما الأولوية (SuggestionSearchPolicy).
internal const val MAX_SUGGESTION_CANDIDATE_WINDOW =
    SuggestionSearchPolicy.MAX_CANDIDATES_PER_KEYSTROKE
internal const val TARGET_SUGGESTION_COUNT = SuggestionSearchPolicy.MAX_SUGGESTIONS

internal class SuggestionCandidateScanWindow(
    private val maxCandidates: Int = MAX_SUGGESTION_CANDIDATE_WINDOW,
    private val targetSuggestions: Int = TARGET_SUGGESTION_COUNT,
) {
    private var scanned = 0
    val remaining: Int get() = (maxCandidates - scanned).coerceAtLeast(0)

    fun limitFor(neededSuggestions: Int): Int = minOf(
        remaining,
        neededSuggestions.coerceAtLeast(0) + (maxCandidates - targetSuggestions).coerceAtLeast(0),
    )

    fun <T> scan(candidates: Sequence<T>, neededSuggestions: Int): Sequence<T> {
        val limit = limitFor(neededSuggestions)
        return candidates.take(limit).onEach { scanned++ }
    }
}

/** Offline suggestions with language-matched bundled vocabulary and on-device learned words. */
class SuggestionEngine private constructor(
    @Volatile private var englishWords: List<String>,
    englishNextWords: Map<String, List<String>>,
    @Volatile private var arabicWords: List<String>,
    arabicNextWords: Map<String, List<String>>,
    arabicCorpusNextWords: Map<String, List<String>> = emptyMap(),
    private val arabicDialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty(),
    arabicCorpusWords: List<String> = emptyList(),
    private val arabicNovelWords: NovelArabicWordShardRepository? = null,
    @Volatile private var turkishWords: List<String> = emptyList(),
    @Volatile private var indonesianWords: List<String> = emptyList(),
    chinesePinyinRecords: List<ChinesePinyinRecord> = emptyList(),
    mappedChinesePinyinReader: ChinesePinyinBinaryReader? = null,
    @Volatile private var koreanWords: List<String> = emptyList(),
    @Volatile private var japaneseReadingRecords: List<JapaneseReadingRecord> = emptyList(),
    mappedJapaneseSuggestionIndex: JapaneseSuggestionIndex? = null,
    @Volatile private var frenchWords: List<String> = emptyList(),
    @Volatile private var spanishWords: List<String> = emptyList(),
    @Volatile private var frenchDictionary: RomanceSuggestionDictionary? = null,
    @Volatile private var spanishDictionary: RomanceSuggestionDictionary? = null,
    @Volatile private var chinesePinyinPackDataAvailable: Boolean = mappedChinesePinyinReader != null || chinesePinyinRecords.isNotEmpty(),
    prevalidatedOptionalWordLanguages: Set<Lang> = emptySet(),
    @Volatile private var turkishMappedIndex: MappedWordPrefixIndex? = null,
    @Volatile private var indonesianMappedIndex: MappedWordPrefixIndex? = null,
    @Volatile private var koreanMappedIndex: MappedWordPrefixIndex? = null,
    arabicWawOverrides: ArabicWawOverrides = ArabicWawOverrides.empty(),
    arabicAlNouns: Set<String> = emptySet(),
    arabicPluralSalim: Map<String, Pair<String, String>> = emptyMap(),
    arabicNounPronounBases: List<ArabicNounPronounBase> = emptyList(),
    arabicFemininePluralPronounBases: Set<String> = emptySet(),
    arabicSoundPluralSingulars: List<String> = emptyList(),
    arabicTaaMarbutaPluralBases: Set<String> = emptySet(),
) {
    // Build static indexes once, while the IME loads this engine on its background executor.
    @Volatile private var englishNextWordsByContext = indexDirectContextCandidates(englishNextWords, Lang.EN)
    // Default continuations for a first-time user: sentence starters plus the
    // most frequent followers in the bundled next-words data. Personal
    // learned followers are added before these, so defaults are displaced
    // gradually, slot by slot, as the user's own context is learned.
    @Volatile private var englishDefaultContinuations =
        defaultContinuations(englishNextWordsByContext, Lang.EN)
    @Volatile private var englishWordsByPrefix = indexWordsByPrefix(englishWords, Lang.EN)

    // All bundled Arabic suggestions live in ONE pool and ONE next-words map; there are
    // no suggestion categories/tiers at suggest time. The notes below only record where
    // each word originally came from (classification as comments, per product decision):
    //   pool order = main dictionary (suggestion_words_ar.txt, rank order preserved),
    //   then corpus words (suggestion_words_ar_corpus.txt), then dialect phrase seed
    //   words (arabic_dialect_phrases.txt), then novel words (novel_words_ar/ shards).
    //   next-words order per context = corpus transitions (next_words_ar_corpus.json),
    //   then static transitions (next_words_ar.json), then dialect phrase transitions.
    // Store each approved lexical base once. Prefixes and attached pronouns are
    // composed only after the typed prefix requests them.
    // Collected non-rational feminine sound plurals that accept pronouns
    // (طلبات، حفلات); rational مسلمات/مؤمنات are not in this set.
    @Volatile private var arabicFemininePluralPronounIdentities: Set<String> =
        arabicFemininePluralPronounBases
            .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    @Volatile private var arabicNounPronounBasesState = run {
        val classified = arabicNounPronounBases
            .filter(ArabicNounFormPolicy::isEligibleBase)
        val known = classified.mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.AR) }
        // Collected accepting plurals that are not classified bases yet
        // (إبداعات) join as bases so their pronoun forms compose on demand.
        val withAccepting = classified + arabicFemininePluralPronounBases
            .filter { suggestionIdentityKey(it, Lang.AR) !in known }
            .map { ArabicNounPronounBase(it, "غير محسوم", "جمع", true) }
        val knownWithAccepting = withAccepting
            .mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.AR) }
        // Every sound plural has its singular available: مسلمات/مسلمة,
        // مؤمنات/مؤمنة, مسلمون/مسلم. Missing singulars join as مفرد bases
        // so they suggest and compose و/ب/pronoun forms like any noun.
        withAccepting + arabicSoundPluralSingulars
            .filter { suggestionIdentityKey(it, Lang.AR) !in knownWithAccepting }
            .map {
                ArabicNounPronounBase(
                    it,
                    if (it.endsWith("ة")) "مؤنث" else "مذكر",
                    "مفرد",
                    true,
                )
            }
    }
    @Volatile private var arabicTaaMarbutaPluralIdentities: Set<String> =
        arabicTaaMarbutaPluralBases
            .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    @Volatile private var arabicNounFormIndex = ArabicNounFormPolicy.buildIndex(
        arabicNounPronounBasesState,
        arabicFemininePluralPronounIdentities,
        arabicTaaMarbutaPluralIdentities,
    )
    @Volatile private var arabicAlNounIdentities: Set<String> = arabicAlNouns
    @Volatile private var arabicWawOverridesState = arabicWawOverrides
    @Volatile private var arabicForbiddenDefinitePronounKeys = ArabicNounFormPolicy
        .forbiddenDefinitePronounForms(arabicNounPronounBasesState)
        .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    @Volatile private var arabicOriginalAlOperatorConfusableKeys =
        ArabicNounFormPolicy.originalArticleOperatorConfusableKeys(
            arabicNounPronounBasesState,
            arabicFemininePluralPronounIdentities,
        )
    // Every classified masculine sound plural (ون and ين), from the plural
    // سالم map plus جمع noun bases, for the universal no-pronoun and
    // ب-genitive-ين-only guard in add().
    @Volatile private var arabicMasculineSoundPluralFormIdentities: Set<String> =
        (arabicPluralSalim.values.flatMap { listOf(it.first, it.second) } +
            arabicNounPronounBasesState
                .filter { it.number == "جمع" && (it.word.endsWith("ون") || it.word.endsWith("ين")) }
                .map(ArabicNounPronounBase::word))
            .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    // Every classified feminine sound plural (ات, جمع), for the ب-singular
    // and retained-ت pronoun guard in add().
    @Volatile private var arabicFeminineSoundPluralFormIdentities: Set<String> =
        arabicNounPronounBasesState
            .filter(ArabicNounFormPolicy::isFeminineSoundPlural)
            .mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.AR) } +
            arabicFemininePluralPronounIdentities +
            arabicNounPronounBasesState
                .mapNotNull {
                    ArabicNounFormPolicy.femininePluralForm(it, arabicTaaMarbutaPluralIdentities)
                }
                .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    // Every stored ات word, classified or not, so a dropped ت is caught
    // even when the plural is not a classified noun base (سياراهم).
    @Volatile private var arabicExpandedAtFormIdentities: Set<String> =
        (arabicWords + arabicCorpusWords)
            .filter { it.trim().endsWith("ات") }
            .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    @Volatile private var arabicPoolWords: List<String> = buildArabicSuggestionPool(
        arabicWords,
        arabicCorpusWords,
        arabicDialectSuggestions.seedWords(),
        arabicNovelWords?.allWords().orEmpty(),
        arabicNounFormIndex,
        arabicAlNounIdentities,
        arabicWawOverridesState,
        arabicMasculineSoundPluralFormIdentities,
        arabicFeminineSoundPluralFormIdentities,
    )
    @Volatile private var arabicWordsByPrefix = indexWordsByPrefix(arabicPoolWords, Lang.AR)
    @Volatile private var arabicPoolIdentities: Set<String> =
        arabicPoolWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }
    // Known noun stems for the universal ال-operator pronoun guard.
    @Volatile private var arabicDefiniteArticleStemIdentities: Set<String> =
        arabicAlNounIdentities +
            arabicNounFormIndex.baseIdentities +
            arabicNounFormIndex.attachedStemIdentities +
            arabicMasculineSoundPluralFormIdentities +
            arabicFeminineSoundPluralFormIdentities
    // Known Arabic word/noun identities used by the cross-source و+ب guard.
    // This set deliberately uses the independent plural classifications, not
    // the ات ending or the pronoun whitelist as a proxy for plural status.
    @Volatile private var arabicWawBaKnownStemIdentities: Set<String> =
        arabicPoolIdentities + arabicAlNounIdentities +
            arabicNounFormIndex.baseIdentities +
            arabicNounFormIndex.attachedStemIdentities +
            arabicMasculineSoundPluralFormIdentities +
            arabicFeminineSoundPluralFormIdentities
    @Volatile private var arabicOriginalWawWords: List<String> =
        arabicPoolWords.filter { isOriginalWawWord(it, arabicPoolIdentities, arabicWawOverridesState) }
    // Context transitions are exact word-to-word targets, not lexical pool entries.
    @Volatile private var arabicNextWordsByContext: Map<String, List<String>> = mergeArabicNextWords(
        indexDirectContextCandidates(arabicCorpusNextWords, Lang.AR),
        indexDirectContextCandidates(arabicNextWords, Lang.AR),
        indexDirectContextCandidates(
            arabicDialectSuggestions.nextWordTransitions().mapKeys { (previous, _) ->
                if (previous.isEmpty()) "^" else previous
            },
            Lang.AR,
        ),
    )
    @Volatile private var arabicDefaultContinuations =
        defaultContinuations(arabicNextWordsByContext, Lang.AR)

    init {
        // Do not retain the raw source list beside the normalized, deduplicated pool.
        arabicWords = arabicPoolWords
    }

    // و-function classification, sorted once at load (background), never per keystroke:
    // a و-initial pool word is original-و when its remainder is not a standalone pool
    // word, plus the user-decided overrides asset (waw_original_overrides.txt).
    // Clitic forms (و + standalone word) are filtered from storage and composed on demand.
    // ال-function: attested noun bases (arabic_al_nouns.txt) whose stored ال
    // form was deleted because the function generates it. ال attaches only
    // to nouns, never to a verb or preposition.
    // Plural سالم function: 2,000 classified singulars (arabic_plural_salim.txt)
    // mapped identity -> (ون form, ين form). The function generates both;
    // stored ون/ين forms were deleted. No ات function (separate, later).
    @Volatile private var arabicPluralSalimForms: Map<String, Pair<String, String>> = arabicPluralSalim
    @Volatile private var turkishWordsByPrefix = indexWordsByPrefix(
        turkishWords,
        Lang.TR,
        alreadyValidated = Lang.TR in prevalidatedOptionalWordLanguages,
    )
    @Volatile private var indonesianWordsByPrefix = indexWordsByPrefix(indonesianWords, Lang.ID)
    @Volatile private var koreanWordsByPrefix = indexWordsByPrefix(koreanWords, Lang.KO)
    @Volatile private var frenchWordsByPrefix = indexWordsByPrefix(frenchWords, Lang.FR)
    @Volatile private var spanishWordsByPrefix = indexWordsByPrefix(spanishWords, Lang.ES)
    @Volatile private var chinesePinyinIndex = mappedChinesePinyinReader?.let { ChinesePinyinIndex(it) }
        ?: chinesePinyinRecords.takeIf { it.isNotEmpty() }?.let(::ChinesePinyinIndex)
    @Volatile private var japaneseSuggestionIndex = mappedJapaneseSuggestionIndex
        ?: japaneseReadingRecords.takeIf { it.isNotEmpty() }?.let(::JapaneseSuggestionIndex)

    /** Bundled Arabic words already read by this engine (warmup pool reuse). */
    internal fun bundledArabicWords(): List<String> = arabicPoolWords

    internal fun arabicPoolWordsForTests(): List<String> = arabicPoolWords

    /** Bundled English words already read by this engine (warmup reuse). */
    internal fun bundledEnglishWords(): List<String> = englishWords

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
        learnedPrefixWords: List<String>? = null,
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
        learnedPrefixWords = learnedPrefixWords,
    )

    /**
     * يملأ خانات الاقتراح الباقية: بعد المستخدم مؤخراً والسياق تأتي تتمات
     * الكلمة السابقة ثم الكلمات الشائعة المطابقة لما يُكتب، فلا يبقى الشريط
     * ناقصاً. وإن لم تطابق الحروف شيئاً بقيت الكلمة المكتوبة وحدها.
     */
    internal fun fillSuggestions(
        current: List<String>,
        prefix: String,
        beforeWord: String,
        language: Lang,
        limit: Int,
        suppressed: Set<String> = emptySet(),
    ): List<String> {
        if (current.size >= limit) return current
        // أثناء الكتابة بالبينيين أو الكانا يكمل محرك اللغة نفسه.
        if ((language == Lang.ZH || language == Lang.JA) && prefix.isNotEmpty()) return current
        val prefixKey = normalizeSuggestionText(prefix, language)
        val contextWords = suggestionContextWords(beforeWord, language)
        val previous = contextWords.lastOrNull()
        val previousKey = previous?.let { contextKey(listOf(it), language) }
        val typedContext = contextWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val hidden = suppressed.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val seen = current.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val result = current.toMutableList()
        val sentenceStart = previous == null

        fun fill(words: Sequence<String>) {
            for (word in words) {
                if (result.size >= limit) return
                val candidate = word.trim()
                if (!isLearnableSuggestionWord(candidate, language)) continue
                val identity = suggestionIdentityKey(candidate, language)
                if (identity in hidden || identity in seen || identity == previousKey || identity in typedContext) continue
                if (prefixKey.isNotEmpty() && (!identity.startsWith(prefixKey) || identity == prefixKey)) continue
                if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(candidate)) continue
                if (SharedSuggestionPolicy.containsBlockedWord(candidate)) continue
                seen += identity
                result += format(candidate, prefix, sentenceStart, language)
            }
        }

        val words = when (language) {
            Lang.AR -> arabicPoolWords
            Lang.EN -> englishWords
            Lang.TR -> turkishWords
            Lang.ID -> indonesianWords
            Lang.KO -> koreanWords
            Lang.FR -> frenchWords
            Lang.ES -> spanishWords
            Lang.ZH, Lang.JA -> emptyList()
        }
        val index = when (language) {
            Lang.AR -> arabicWordsByPrefix
            Lang.EN -> englishWordsByPrefix
            Lang.TR -> turkishWordsByPrefix
            Lang.ID -> indonesianWordsByPrefix
            Lang.KO -> koreanWordsByPrefix
            Lang.FR -> frenchWordsByPrefix
            Lang.ES -> spanishWordsByPrefix
            Lang.ZH, Lang.JA -> emptyMap()
        }
        if (previousKey != null) {
            val next = when (language) {
                Lang.AR -> arabicNextWordsByContext
                Lang.EN -> englishNextWordsByContext
                else -> emptyMap()
            }
            fill(next[previousKey].orEmpty().asSequence())
        }
        if (prefixKey.isEmpty()) {
            fill(GENERAL_STARTERS[language].orEmpty().asSequence())
            fill(words.asSequence())
        } else {
            fill(wordsForPrefix(words, index, prefixKey, language).asSequence())
            if (language == Lang.AR && result.size < limit) {
                fill(ArabicFunctionLexicon.current?.suggest(prefix, TARGET_SUGGESTION_COUNT * 2).orEmpty().asSequence())
            }
            val literal = prefix.trim()
            if (result.isEmpty() && prefixKey !in hidden && isLearnableSuggestionWord(literal, language) &&
                !ArabicWordExclusionPolicyProvider.current().containsBlockedWord(literal) &&
                !SharedSuggestionPolicy.containsBlockedWord(literal)
            ) result += literal
        }
        return result
    }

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
        Lang.TR -> turkishMappedIndex != null || turkishWords.isNotEmpty()
        Lang.ID -> indonesianMappedIndex != null || indonesianWords.isNotEmpty()
        Lang.ZH -> chinesePinyinIndex != null && chinesePinyinPackDataAvailable
        Lang.KO -> koreanMappedIndex != null || koreanWords.isNotEmpty()
        Lang.JA -> japaneseSuggestionIndex != null
        Lang.FR -> frenchDictionary != null || frenchWords.isNotEmpty()
        Lang.ES -> spanishDictionary != null || spanishWords.isNotEmpty()
        else -> false
    }

    /** True when this engine already serves real (non-fallback) suggestions for [language]. */
    internal fun hasLanguageSuggestions(language: Lang): Boolean = when (language) {
        Lang.AR -> arabicPoolWords.size > 12
        Lang.EN -> englishWords.size > 12
        else -> hasOptionalLanguageSuggestions(language)
    }

    /**
     * Installs ONE already-loaded language into this engine, leaving every other
     * language untouched. Used when a language is newly enabled: only that
     * language loads (in the background) and becomes usable immediately,
     * without rebuilding already-loaded languages.
     */
    @Synchronized
    internal fun installLanguageFrom(source: SuggestionEngine, language: Lang) {
        when (language) {
            Lang.AR -> {
                arabicNounPronounBasesState = source.arabicNounPronounBasesState
                arabicNounFormIndex = source.arabicNounFormIndex
                arabicForbiddenDefinitePronounKeys = source.arabicForbiddenDefinitePronounKeys
                arabicOriginalAlOperatorConfusableKeys = source.arabicOriginalAlOperatorConfusableKeys
                arabicWords = source.arabicWords
                arabicPoolWords = source.arabicPoolWords
                arabicNextWordsByContext = source.arabicNextWordsByContext
                arabicDefaultContinuations = source.arabicDefaultContinuations
                arabicWordsByPrefix = source.arabicWordsByPrefix
                arabicWawOverridesState = source.arabicWawOverridesState
                arabicPoolIdentities = source.arabicPoolIdentities
                arabicOriginalWawWords = source.arabicOriginalWawWords
                arabicAlNounIdentities = source.arabicAlNounIdentities
                arabicPluralSalimForms = source.arabicPluralSalimForms
                arabicMasculineSoundPluralFormIdentities =
                    source.arabicMasculineSoundPluralFormIdentities
                arabicFeminineSoundPluralFormIdentities =
                    source.arabicFeminineSoundPluralFormIdentities
                arabicExpandedAtFormIdentities = source.arabicExpandedAtFormIdentities
                arabicDefiniteArticleStemIdentities =
                    source.arabicDefiniteArticleStemIdentities
                arabicFemininePluralPronounIdentities =
                    source.arabicFemininePluralPronounIdentities
                arabicTaaMarbutaPluralIdentities =
                    source.arabicTaaMarbutaPluralIdentities
            }
            Lang.EN -> {
                englishWords = source.englishWords
                englishNextWordsByContext = source.englishNextWordsByContext
                englishDefaultContinuations = source.englishDefaultContinuations
                englishWordsByPrefix = source.englishWordsByPrefix
            }
            else -> installOptionalLanguageSuggestionsFrom(source, setOf(language.id))
        }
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
            turkishMappedIndex = source.turkishMappedIndex
        }
        if (Lang.ID.id in languageIds) {
            indonesianWords = source.indonesianWords
            indonesianWordsByPrefix = source.indonesianWordsByPrefix
            indonesianMappedIndex = source.indonesianMappedIndex
        }
        if (Lang.ZH.id in languageIds) {
            chinesePinyinIndex = source.chinesePinyinIndex
            chinesePinyinPackDataAvailable = source.chinesePinyinPackDataAvailable
        }
        if (Lang.KO.id in languageIds) {
            koreanWords = source.koreanWords
            koreanWordsByPrefix = source.koreanWordsByPrefix
            koreanMappedIndex = source.koreanMappedIndex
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

    /**
     * الترتيب النهائي للشريط حسب الأحدث استخداماً لكل اللغات، وهو الكلمة الأخيرة
     * على أي ترتيب آخر: الأحدث في الخانة الأولى (وسط الصف السفلي) ثم قبله وهكذا.
     * قبل أي حرف: ما كُتب بعد هذا السياق فقط والباقي كلمات عامة. أثناء الكتابة:
     * ما يطابق المكتوب من السياق ثم من آخر الكلمات.
     */
    internal fun orderByRecency(
        current: List<String>,
        prefix: String,
        beforeWord: String,
        language: Lang,
        learnedRecentNextWords: Map<String, List<String>>,
        learnedPrefixWords: List<String>,
        limit: Int,
        suppressed: Set<String> = emptySet(),
    ): List<String> {
        if (current.firstOrNull() == SharedSuggestionPolicy.REMINDER_PHRASE) return current
        // الصينية واليابانية بلا مسافات: سياقهما آخر الأحرف، والمطابقة بالنطق.
        val byCharacters = language == Lang.ZH || language == Lang.JA
        val prefixKey = normalizeSuggestionText(prefix, language)
        val typing = if (byCharacters) prefix.isNotBlank() else prefixKey.isNotEmpty()
        val contextWords = suggestionContextWords(beforeWord, language)
        val previousKey = if (byCharacters) null else
            contextWords.lastOrNull()?.let { contextKey(listOf(it), language) }
        val typedContext = if (byCharacters) emptySet() else
            contextWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val hidden = suppressed.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val globalRecent = learnedRecentNextWords[
            if (byCharacters) LocalSuggestionLearningData.GLOBAL_CHOICES_CONTEXT
            else LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
        ].orEmpty()
        // السياق أولاً (الأطول ثم الأقصر، أو بداية الجملة) سواء قبل الكتابة أو
        // أثناءها، ثم آخر الكلمات عموماً أثناء الكتابة فقط.
        val contextKeys = if (byCharacters) choiceContextKeys(beforeWord)
            else suggestionContextKeys(contextWords, language)
        val followers = contextKeys.flatMap { learnedRecentNextWords[it].orEmpty() }
        val personal = if (!typing) followers else followers + globalRecent + learnedPrefixWords
        val recent = personal.asSequence().map { it.trim() }.filter { candidate ->
            val identity = suggestionIdentityKey(candidate, language)
            val matches = !typing || when (language) {
                Lang.ZH -> chinesePinyinMatchesSuggestion(candidate, prefix)
                Lang.JA -> japaneseReadingMatches(candidate, prefix)
                else -> identity.startsWith(prefixKey) && identity != prefixKey
            }
            matches && isLearnableSuggestionWord(candidate, language) && identity !in hidden &&
                identity != previousKey &&
                // الكلمة التي واوها أصلية (وكالة) لا تظهر تحت واو العطف.
                !(language == Lang.AR && prefixKey.length >= 2 && prefixKey.startsWith("و") &&
                    isOriginalWawWord(candidate, arabicPoolIdentities, arabicWawOverridesState)) &&
                !ArabicWordExclusionPolicyProvider.current().containsBlockedWord(candidate) &&
                !SharedSuggestionPolicy.containsBlockedWord(candidate)
        }.map { if (byCharacters) it else format(it, prefix, contextWords.isEmpty(), language) }.toList()
        if (byCharacters && recent.isEmpty()) return current
        // قبل أي حرف: الخانات التي لا يملؤها هذا السياق كلمات عامة، لا كلمات
        // المستخدم من سياقات أخرى.
        val elsewhere = if (!typing && !byCharacters) {
            globalRecent.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        } else emptySet<String>()
        val (emojis, words) = current.filter { it.isNotBlank() }
            .partition { EmojiSuggestionBounds.isEmojiOnly(it) }
        val others = words.filterNot {
            val id = suggestionIdentityKey(it, language)
            id in elsewhere || id in typedContext
        }
        val ordered = (recent + others).distinctBy { suggestionIdentityKey(it, language) }
        return ordered.take((limit - emojis.size).coerceAtLeast(0)) + emojis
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
        learnedPrefixWords: List<String>? = null,
    ): List<String> {
        if (language == Lang.ZH) {
            if (prefix.isBlank()) return emptyList()
            return chinesePinyinIndex?.suggest(
                input = prefix,
                maxSuggestions = limit,
                learned = if (enabled) learned else emptyMap(),
                suppressedCandidates = suppressedCandidates,
                personalWords = if (enabled) personalChinesePinyinWords else emptyList(),
            ).orEmpty()
        }
        if (language == Lang.AR && ArabicFunctionLexicon.current != null) {
            return suggestArabicFunctional(
                prefix = prefix,
                beforeWord = beforeWord,
                learned = learned,
                enabled = enabled,
                learnedNextWords = learnedNextWords,
                learnedRecentNextWords = learnedRecentNextWords,
                learnedRecentWords = learnedRecentWords,
                limit = limit,
                suppressedCandidates = suppressedCandidates,
                learnedPrefixWords = learnedPrefixWords,
            )
        }
        val prefixKey = normalizeSuggestionText(prefix, language)
        val contextWords = suggestionContextWords(beforeWord, language)
        val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), language) }
        val ordered = linkedMapOf<String, String>()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        val typedContext = contextWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        fun matchesCurrentPrefix(candidate: String): Boolean = when {
            prefixKey.isEmpty() -> true
            language == Lang.JA -> japaneseSuggestionIndex?.matchesInput(candidate, prefix) == true
            else -> suggestionIdentityKey(candidate, language).startsWith(prefixKey)
        }
        val recentCandidates = sequence {
            yieldAll(learnedRecentWords)
            yieldAll(learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty())
        }.distinctBy { suggestionIdentityKey(it, language) }
        // المتعلم/المستخدم مسبقاً أولاً وخارج حد العشرين: لا يُقتطع
        // منه شيء قبل فحصه، فيأخذ مكانه قبل مرشحات الإضافة.
        val personalRecent = if (language == Lang.AR) {
            recentCandidates.toList()
        } else {
            buildList {
                addAll(learnedRecentWords)
                addAll(learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty())
            }
        }
        val learnedFallbackWords by lazy { learned.keys.toList().asReversed() }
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
            Lang.AR -> arabicPoolWords
            Lang.EN -> englishWords
            Lang.TR -> turkishWords
            Lang.ID -> indonesianWords
            Lang.ZH -> emptyList()
            Lang.KO -> koreanWords
            Lang.JA -> emptyList()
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

        // 25% rule support (all languages): words the user has used are exempt.
        val literalPrefixForCoverage = prefix.trim()
        val usedIdentities: Set<String> by lazy {
            val used = hashSetOf<String>()
            // Every language, not Arabic only: a word the user has used is
            // exempt from the 25% rule even when it reaches add() through
            // the dictionary (personal learning disabled, so the personal
            // tier above never added it with personal = true).
            learned.keys.forEach { used += suggestionIdentityKey(it, language) }
            learnedRecentWords.forEach { used += suggestionIdentityKey(it, language) }
            previousContextKey?.let { key ->
                learnedNextWords[key]?.keys?.forEach { used += suggestionIdentityKey(it, language) }
            }
            learnedRecentNextWords.values.forEach { list ->
                list.forEach { used += suggestionIdentityKey(it, language) }
            }
            used
        }

        val candidateWindow = SuggestionCandidateScanWindow()
        fun rankedCandidateWindow(prefix: String, candidates: Sequence<String>, neededSuggestions: Int): Iterable<String> =
            candidateWindow.scan(candidates, neededSuggestions).toList()
        fun candidateWordsForPrefix(prefix: String): Iterable<String> {
            var candidates = wordsForPrefix(dictionaryWords, dictionaryIndex, prefix, language).asSequence()
            // 25% rule: scan only the length groups the typed letters can cover (the
            // bucket is sorted by length), never the whole list.
            if (language == Lang.AR && arabicPrefixRuleEnabled && prefix.isNotEmpty() && prefix == prefixKey) {
                candidates = candidates
                    .filter { ArabicPrefixCoveragePolicy.covers(literalPrefixForCoverage, it) }
            }
            return rankedCandidateWindow(prefix, candidates, (limit - ordered.size).coerceAtLeast(0))
        }

        // و-function (Arabic only): a leading و is a conjunction operator, not part of
        // the suggested word. Suggestions are computed from the remainder over the
        // whole pool and shown/inserted with و attached, exactly as displayed.
        val wawPrefix = language == Lang.AR && prefixKey.startsWith("و")
        val wawRemainder = if (wawPrefix) prefixKey.drop(1) else ""
        // ال-function (Arabic only): ال is an operator over nouns, not stored
        // per word. وال/بال are composite: the و/ب is not counted, reliance
        // is on ال only, so وال/بال show the same seven as ال with و/ب
        // prepended, and personal ranking is by ال across all three. The
        // noun classification (arabic_al_nouns.txt) is shared by ال/وال/بال
        // and reusable for later لل/فال. بال forms are generated from the
        // classified nouns, never treated as unknown stored words.
        val literalPrefix = prefix.trim()
        val alOperator = when {
            language != Lang.AR -> null
            // وبال composite mirrors بال with و prepended (وبالغياب);
            // reliance is on ال only, و/ب are not counted.
            literalPrefix.startsWith("وبال") -> "وب"
            literalPrefix.startsWith("وال") -> "و"
            literalPrefix.startsWith("بال") -> "ب"
            literalPrefix.startsWith("ال") -> ""
            else -> null
        }
        val alPrefix = alOperator != null
        val alRemainder = if (alPrefix) prefixKey.drop(alOperator!!.length + 2) else ""
        val baOperator = if (
            language == Lang.AR && literalPrefix.length > 1 && literalPrefix.startsWith("ب") &&
            !literalPrefix.startsWith("بال")
        ) "ب" else null

        fun isAlPronounForSourceRoot(identity: String): Boolean {
            if (identity in arabicAlNounIdentities) return false
            for (operator in listOf("ووبال", "وبال", "وال", "بال", "ال")) {
                if (!identity.startsWith(operator)) continue
                val remainder = identity.drop(operator.length)
                for (suffix in ArabicNounFormPolicy.pronounSuffixes) {
                    if (!remainder.endsWith(suffix)) continue
                    val stem = remainder.dropLast(suffix.length)
                    if (stem in arabicAlNounIdentities ||
                        (stem.endsWith("ت") && stem.dropLast(1) + "ة" in arabicAlNounIdentities)
                    ) return true
                }
            }
            return false
        }

        fun isForbiddenDirectWawBaNounForm(identity: String, wawComposedBase: String? = null): Boolean {
            if (!identity.startsWith("وب") || identity.startsWith("وبال")) return false
            val wawBaseIdentity = wawComposedBase?.let { suggestionIdentityKey(it, Lang.AR) }
                ?: identity.drop(1)
            val knownWawBase = wawComposedBase != null ||
                wawBaseIdentity in arabicPoolIdentities ||
                wawBaseIdentity in arabicAlNounIdentities ||
                wawBaseIdentity in arabicNounFormIndex.baseIdentities
            val wawBaseIsClassifiedNoun =
                wawBaseIdentity in arabicAlNounIdentities ||
                    wawBaseIdentity in arabicNounFormIndex.baseIdentities
            if (knownWawBase && (wawBaseIsClassifiedNoun || !isArabicFunctionDerivedForm(
                    wawBaseIdentity,
                    arabicPoolIdentities,
                    arabicNounFormIndex,
                    arabicAlNounIdentities,
                    arabicWawOverridesState,
                    arabicMasculineSoundPluralFormIdentities,
                    arabicFeminineSoundPluralFormIdentities,
                )
            )) return false

            val bareAfterWawAndBa = identity.drop(2)
            if (bareAfterWawAndBa in arabicWawBaKnownStemIdentities) return true
            return ArabicNounFormPolicy.pronounSuffixes.any { suffix ->
                bareAfterWawAndBa.endsWith(suffix) &&
                    bareAfterWawAndBa.dropLast(suffix.length) in arabicWawBaKnownStemIdentities
            }
        }

        fun add(
            candidateText: String,
            personal: Boolean = false,
            directContinuation: Boolean = false,
            bypassPrefixCheck: Boolean = false,
            functionGeneratedForm: Boolean = false,
            allowExactTyped: Boolean = false,
            wawComposedBase: String? = null,
        ): Boolean {
            val candidate = candidateText.trim()
            if (!isLearnableSuggestionWord(candidate, language)) return false
            if (language == Lang.JA && !JapaneseScriptPolicy.containsKanji(candidate)) return false
            if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(candidate)) return false
            val identity = suggestionIdentityKey(candidate, language)
            if (language == Lang.AR && isForbiddenDirectWawBaNounForm(identity, wawComposedBase)) return false
            // Two و before ب is impossible: ووبال is never suggested.
            if (language == Lang.AR && identity.startsWith("ووبال")) return false
            // Doubled alif is a useless duplicate weighing on the
            // dictionary: طلباات is deleted, طلبات remains.
            if (language == Lang.AR && identity.contains("اا") && candidate.none { it == 'أ' || it == 'إ' || it == 'آ' }) return false
            if (language == Lang.AR && ArabicNounFormPolicy.isForbiddenMasculineSoundPluralForm(
                    identity,
                    arabicMasculineSoundPluralFormIdentities,
                )
            ) return false
            if (language == Lang.AR && ArabicNounFormPolicy.isForbiddenFeminineSoundPluralForm(
                    identity,
                    arabicFeminineSoundPluralFormIdentities,
                    arabicExpandedAtFormIdentities,
                    arabicFemininePluralPronounIdentities,
                )
            ) return false
            if (language == Lang.AR && ArabicNounFormPolicy.isForbiddenDefiniteArticlePronounForm(
                    identity,
                    arabicDefiniteArticleStemIdentities,
                    arabicAlNounIdentities + arabicOriginalAlOperatorConfusableKeys,
                )
            ) return false
            if (language == Lang.AR && !functionGeneratedForm && !directContinuation && isArabicFunctionDerivedForm(
                    candidate,
                    arabicPoolIdentities,
                    arabicNounFormIndex,
                    arabicAlNounIdentities,
                    arabicWawOverridesState,
                    arabicMasculineSoundPluralFormIdentities,
                    arabicFeminineSoundPluralFormIdentities,
                )
            ) return false
            if (language == Lang.AR && identity !in arabicAlNounIdentities &&
                (identity in arabicForbiddenDefinitePronounKeys || isAlPronounForSourceRoot(identity))
            ) return false
            if ((!bypassPrefixCheck && !matchesCurrentPrefix(candidate)) || identity in suppressed) return false
            if (directContinuation && identity == previousContextKey) return false
            if (language != Lang.JA && prefixKey.isNotEmpty() && identity == prefixKey && !allowExactTyped) return false
            if (!directContinuation && identity in typedContext) return false
            if (!personal && SharedSuggestionPolicy.containsBlockedWord(candidate)) return false
            if (arabicPrefixRuleEnabled && !personal && prefixKey.isNotEmpty() &&
                !ArabicPrefixCoveragePolicy.covers(literalPrefixForCoverage, candidate) &&
                identity !in usedIdentities
            ) return false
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

        // Compose و+base for the و-function. The composed form passes every filter in
        // add() (blocked on the composed token, suppressed, exact-typed), and a
        // suppressed/deleted base never reappears wearing و.
        fun addWawComposed(base: String, personal: Boolean = false): Boolean {
            val trimmed = base.trim()
            if (trimmed.isEmpty()) return false
            if (suggestionIdentityKey(trimmed, Lang.AR) in suppressed) return false
            return add(
                "و" + trimmed,
                personal = personal,
                functionGeneratedForm = true,
                wawComposedBase = trimmed,
            )
        }

        /** Compose only from eligible source roots matching the typed stem/prefix. */
        fun addArabicNounFunctionForms(operatorPrefix: String, typedRemainder: String) {
            if (language != Lang.AR || typedRemainder.isEmpty()) return
            val candidates = ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, typedRemainder)
            val recentBaRanks = if (enabled && operatorPrefix == "ب") {
                val ranks = linkedMapOf<String, Int>()
                (personalRecent + learnedFallbackWords)
                    .distinctBy { suggestionIdentityKey(it, Lang.AR) }
                    .forEachIndexed { rank, recentWord ->
                        val identity = suggestionIdentityKey(recentWord, Lang.AR)
                        if (identity in arabicNounFormIndex.baseIdentities ||
                            !identity.startsWith("ب") || identity.startsWith("بال")
                        ) return@forEachIndexed
                        val bareFragment = identity.drop(1)
                        for (base in ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, bareFragment)) {
                            if (!base.acceptsDefiniteArticle) continue
                            if (ArabicNounFormPolicy.generateBaForms(base, arabicFemininePluralPronounIdentities).any {
                                    suggestionIdentityKey(it, Lang.AR) == identity
                                }
                            ) {
                                ranks.putIfAbsent(suggestionIdentityKey(base.word, Lang.AR), rank)
                                break
                            }
                        }
                    }
                ranks
            } else emptyMap()
            val rankedCandidates = if (recentBaRanks.isEmpty()) candidates else candidates.withIndex()
                .sortedWith(
                    compareBy<IndexedValue<ArabicNounPronounBase>> {
                        recentBaRanks[suggestionIdentityKey(it.value.word, Lang.AR)] ?: Int.MAX_VALUE
                    }.thenBy(IndexedValue<ArabicNounPronounBase>::index),
                )
                .map(IndexedValue<ArabicNounPronounBase>::value)
            for (base in rankedCandidates) {
                if (ordered.size >= limit) return
                val forms = if (operatorPrefix == "ب") {
                    ArabicNounFormPolicy.generateBaForms(base, arabicFemininePluralPronounIdentities).take(1)
                } else {
                    ArabicNounFormPolicy.generateBareForms(base)
                }
                for (form in forms) {
                    if (ordered.size >= limit) return
                    val composed = operatorPrefix + if (operatorPrefix == "ب") form.removePrefix("ب") else form
                    if (suggestionIdentityKey(composed, Lang.AR).startsWith(prefixKey)) {
                        add(composed, functionGeneratedForm = true, allowExactTyped = true)
                    }
                }
            }
        }

        /** Recent ب-function forms are contextual fillers only after ordinary ب words. */
        fun recentBaFormSuggestions(): List<String> {
            if (!enabled) return emptyList()
            val seen = hashSetOf<String>()
            return buildList {
                (personalRecent + learnedFallbackWords)
                    .distinctBy { suggestionIdentityKey(it, Lang.AR) }
                    .forEach { recentWord ->
                        val identity = suggestionIdentityKey(recentWord, Lang.AR)
                        if (identity in arabicNounFormIndex.baseIdentities ||
                            !identity.startsWith("ب") || identity.startsWith("بال")
                        ) return@forEach
                        val rootFragment = identity.drop(1)
                        val matched = ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, rootFragment)
                            .any { base ->
                                ArabicNounFormPolicy.generateBaForms(base, arabicFemininePluralPronounIdentities).any {
                                    suggestionIdentityKey(it, Lang.AR) == identity
                                }
                            }
                        if (matched && seen.add(identity)) this.add(recentWord.trim())
                    }
            }
        }

        // Context candidates under a و prefix: a saved و-token is suggested as-is;
        // a saved base word is suggested with و attached. In its own context this
        // tier is mandatory-first (added before every other tier below).
        fun addWawContextAll(candidates: Iterable<String>, personal: Boolean) {
            for (candidate in candidates) {
                if (ordered.size >= limit) return
                val trimmed = candidate.trim()
                if (trimmed.isEmpty()) continue
                val identity = suggestionIdentityKey(trimmed, Lang.AR)
                when {
                    identity.startsWith("و") -> add(trimmed, personal = personal, directContinuation = true)
                    wawRemainder.isNotEmpty() && identity.startsWith(wawRemainder) ->
                        addWawComposed(trimmed, personal = personal)
                }
            }
        }

        // ب + sound masculine plural is genitive ين, never ون:
        // بالمؤمنين, not بالمؤمنون. ال alone keeps both ون/ين. Only when
        // the ين counterpart is attested (مؤمنين), so قانون/تلفون stay ون.
        // Chars before ال in a saved token: وبال 2, وال/بال 1, ال 0, else -1.
        fun savedAlOperatorLength(identity: String): Int = when {
            identity.startsWith("وبال") -> 2
            identity.startsWith("وال") || identity.startsWith("بال") -> 1
            identity.startsWith("ال") -> 0
            else -> -1
        }

        fun balYenForm(form: String): String {
            // ب present (بال or وبال) => genitive ين only, never ون:
            // بالمؤمنين / وبالمؤمنين. ال/وال alone keep both forms.
            val operatorLength = when {
                form.startsWith("وبال") -> 4
                form.startsWith("بال") -> 3
                else -> return form
            }
            if (!form.endsWith("ون") || form.length < operatorLength + 3) return form
            val yen = form.dropLast(2) + "ين"
            val yenBare = yen.drop(operatorLength)
            val bareWawN = form.drop(operatorLength)
            return if (suggestionIdentityKey(yen, Lang.AR) in arabicPoolIdentities ||
                suggestionIdentityKey(yenBare, Lang.AR) in arabicAlNounIdentities ||
                suggestionIdentityKey(yenBare, Lang.AR) in arabicPoolIdentities ||
                arabicPluralSalimForms.values.any {
                    suggestionIdentityKey(it.first, Lang.AR) == suggestionIdentityKey(bareWawN, Lang.AR)
                }
            ) yen else form
        }

        // Plural سالم function: typing a classified singular fully suggests
        // its ون/ين forms (مؤمن -> مؤمنون/مؤمنين), also while typing into
        // the suffix (مؤمنو/مؤمني). Prefixes و/ال/وال keep both forms;
        // ب/بال/وبال are genitive, ين only. Only while the cursor is in
        // the word (a non-empty typed prefix); after a space the normal
        // context tiers above decide. Saved context stays exact (added
        // earlier, mandatory-first); blocked/suppressed filtering in add(),
        // and a suppressed singular never revives wearing ون/ين.
        fun addPluralSalim(operatorPrefix: String, remainder: String, genitiveYenOnly: Boolean) {
            if (remainder.isEmpty() || ordered.size >= limit) return
            val exact = arabicPluralSalimForms[remainder]
            var singularIdentity = remainder
            val forms = when {
                exact != null -> listOf(exact.first, exact.second)
                else -> {
                    // Typed into the suffix: مؤمنو -> مؤمنون, مؤمني -> مؤمنين.
                    var matched: List<String>? = null
                    for (drop in 1..2) {
                        if (remainder.length <= drop) continue
                        val singular = remainder.dropLast(drop)
                        val typedSuffix = remainder.takeLast(drop)
                        val pair = arabicPluralSalimForms[singular] ?: continue
                        matched = listOf(pair.first, pair.second).filter {
                            suggestionIdentityKey(it, Lang.AR).drop(singular.length).startsWith(typedSuffix)
                        }
                        if (matched.isNotEmpty()) {
                            singularIdentity = singular
                            break
                        }
                    }
                    matched.orEmpty()
                }
            }
            if (singularIdentity in suppressed) return
            for (form in forms) {
                if (ordered.size >= limit) return
                if (genitiveYenOnly && form.endsWith("ون")) continue
                // منقوص singulars drop their final ي in the plural
                // (مصلي -> مصلون), so the generated form does not start
                // with the typed singular; it is still its completion.
                add(operatorPrefix + form, bypassPrefixCheck = true, functionGeneratedForm = true)
            }
        }

        // Compose (و)ال+base for the ال-function. ال attaches only to nouns:
        // a verb or preposition base never composes. A final ه after ال is
        // ة (السلامه -> السلامة): a pronoun is impossible after ال.
        fun addAlComposed(base: String, personal: Boolean = false): Boolean {
            val trimmed = base.trim()
            if (trimmed.isEmpty()) return false
            if (suggestionIdentityKey(trimmed, Lang.AR) in suppressed) return false
            if (!isArabicNounForAl(trimmed, arabicAlNounIdentities, arabicPoolIdentities)) return false
            return add(
                balYenForm(alComposedForm(trimmed, alOperator ?: "")),
                personal = personal,
                functionGeneratedForm = true,
            )
        }

        // Saved context stays exactly as saved: an ال/وال token is suggested
        // verbatim in its own context, never rewritten or deleted. A saved
        // bare noun composes with ال only when the typed prefix asks for it.
        fun addAlContextAll(candidates: Iterable<String>, personal: Boolean) {
            for (candidate in candidates) {
                if (ordered.size >= limit) return
                val trimmed = candidate.trim()
                if (trimmed.isEmpty()) continue
                val identity = suggestionIdentityKey(trimmed, Lang.AR)
                val savedOperator = savedAlOperatorLength(identity)
                when {
                    savedOperator >= 0 ->
                        // Same operator: verbatim exactly as saved, never
                        // rewritten (بالمؤمنون saved stays بالمؤمنون).
                        // Other operator: swap it, rest exactly as saved
                        // (repeated letters preserved), genitive ين with ب.
                        add(
                            if (identity.startsWith((alOperator ?: "") + "ال"))
                                if (trimmed.endsWith("ه")) trimmed.dropLast(1) + "ة" else trimmed
                            else balYenForm((alOperator ?: "") + trimmed.drop(savedOperator)),
                            personal = personal, directContinuation = true,
                        )
                    alRemainder.isNotEmpty() && identity.startsWith(alRemainder) ->
                        addAlComposed(trimmed, personal = personal)
                }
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
                // Under a و prefix a saved base word competes as و+base in its context.
                val displayKey = if (wawPrefix && wawRemainder.isNotEmpty() &&
                    !suggestionIdentityKey(key, language).startsWith("و") &&
                    suggestionIdentityKey(key, language).startsWith(wawRemainder)
                ) "و" + key.trim() else key
                val identity = suggestionIdentityKey(displayKey, language)
                if (!matchesCurrentPrefix(displayKey) || identity in suppressed ||
                    suggestionIdentityKey(key, language) in suppressed ||
                    identity == previousContextKey ||
                    (language != Lang.JA && identity == prefixKey) || identity in ordered
                ) return@forEachIndexed
                val existing = bestByIdentity[identity]
                if (existing == null || count > existing.count) {
                    bestByIdentity[identity] = RankedWord(displayKey, count, sourceOrder)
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

        // The user's own longer contexts (up to seven words, or the sentence start) lead;
        // the immediately preceding word alone follows.
        if (enabled) {
            val longer = longContextWords(contextWords, language, learnedNextWords, learnedRecentNextWords)
            when {
                alPrefix -> addAlContextAll(longer, personal = true)
                wawPrefix -> addWawContextAll(longer, personal = true)
                else -> addAll(longer, personal = true, directContinuation = true)
            }
        }
        if (enabled && previousContextKey != null) {
            if (alPrefix) {
                addAlContextAll(learnedRecentNextWords[previousContextKey].orEmpty(), personal = true)
            } else if (wawPrefix) {
                addWawContextAll(learnedRecentNextWords[previousContextKey].orEmpty(), personal = true)
            } else {
                addAll(
                    learnedRecentNextWords[previousContextKey].orEmpty(),
                    personal = true,
                    directContinuation = true,
                )
            }
            addAll(countRankedDirectWords(), personal = true, directContinuation = true)
        }

        // Personal completions matching the typed prefix come ahead of bundled continuations
        // so slot #1 is always the user's most recently used match for the typed letters.
        if (enabled && prefixKey.isNotEmpty() && ordered.size < limit && !alPrefix && !wawPrefix) {
            addAll(personalRecent, personal = true)
            if (ordered.size < limit) {
                addAll(learnedPrefixWords ?: learnedFallbackWords, personal = true)
            }
        }

        // Bundled continuations come from the one next-words map (for Arabic, the merged
        // pool map above); personal/learned words above are the user's own data, not a
        // bundled category.
        if (previousContextKey != null) {
            if (alPrefix) {
                // Deferred: personal/default ال ranking first; static fills
                // after it in the ال branch. Saved forms stay verbatim.
            } else if (wawPrefix && wawRemainder.isNotEmpty()) {
                // Deferred: personal recency for the letter after و ranks before
                // bundled continuations; static fills after it in the و branch.
            } else if (wawPrefix) {
                addWawContextAll(staticNextByContext[previousContextKey].orEmpty(), personal = false)
            } else {
                addAll(staticNextByContext[previousContextKey].orEmpty(), directContinuation = true)
            }
        } else if (contextWords.isEmpty() && prefixKey.isEmpty()) {
            // At a sentence start with no typed prefix, show only common bundled candidates.
            addAll(staticNextByContext["^"].orEmpty())
        }

        // Default continuations: after any completed word a first-time user
        // still gets sensible suggestions, even when the bundled data has no
        // entry for that previous word. Personal followers above already took
        // the top recency slots, so each learned follower pushes one default
        // out. Blocked words are filtered inside add().
        if (prefixKey.isEmpty() && previousContextKey != null && ordered.size < limit) {
            addAll(
                when (language) {
                    Lang.AR -> arabicDefaultContinuations
                    Lang.EN -> englishDefaultContinuations
                    else -> emptyList()
                },
            )
        }

        // Personal completions are a prefix tier, never a global filler after a completed word.
        // Under a و prefix the user's own و-words (e.g. وش) still lead, except an
        // original-و word never appears under و+letter (وكالة not under وك; it
        // comes through وو). Personal base words rank in the و branch below.
        if (enabled && prefixKey.isNotEmpty() && ordered.size < limit && wawPrefix && wawRemainder.isEmpty()) {
            val personal = personalRecent + (learnedPrefixWords ?: learnedFallbackWords)
            addAll(
                personal.filter { suggestionIdentityKey(it, language).startsWith(prefixKey) },
                personal = true,
            )
        }

        // Prefix completions come from the one pool index below; there are no separate
        // corpus/dialect/novel passes.

        // Direct continuations and prefix-matched personal words keep their ranks; the
        // dictionary only fills any remaining slots, including after a completed word.
        if (alPrefix && ordered.size < limit) {
            // Personal ال choices first, gradually replacing the seven
            // defaults: his last chosen ال words at ال alone, and at
            // ال+letter his last seven chosen nouns with that letter,
            // ال prepended, word unchanged. وال mirrors ال exactly.
            if (enabled && ordered.size < limit) {
                val personalBases = (personalRecent + learnedFallbackWords)
                    .distinctBy { suggestionIdentityKey(it, Lang.AR) }
                var personalAdded = 0
                for (personalWord in personalBases) {
                    if (ordered.size >= limit || personalAdded >= 7) break
                    val trimmed = personalWord.trim()
                    val identity = suggestionIdentityKey(trimmed, Lang.AR)
                    val savedOperator = savedAlOperatorLength(identity)
                    val added = when {
                        savedOperator >= 0 ->
                            if (alRemainder.isEmpty() ||
                                identity.drop(savedOperator + 2).startsWith(alRemainder)
                            ) {
                                add(
                                    balYenForm((alOperator ?: "") + trimmed.drop(savedOperator)),
                                    personal = true,
                                    functionGeneratedForm = true,
                                )
                            } else false
                        alRemainder.isNotEmpty() && identity.startsWith(alRemainder) ->
                            addAlComposed(trimmed, personal = true)
                        else -> false
                    }
                    if (added) personalAdded++
                }
            }
            if (previousContextKey != null && ordered.size < limit) {
                addAlContextAll(staticNextByContext[previousContextKey].orEmpty(), personal = false)
            }
            // وبال... may be the general و operator on a lexical بال... word (e.g. وبالطو).
            // Compose it through the same helper as ordinary و suggestions, guarded by reviewed keys.
            if (ordered.size < limit && alOperator == "وب") {
                for (base in candidateWordsForPrefix(wawRemainder)) {
                    if (ordered.size >= limit) break
                    if (suggestionIdentityKey("و$base", Lang.AR) in arabicOriginalAlOperatorConfusableKeys) {
                        addWawComposed(base)
                    }
                }
                addArabicNounFunctionForms("و", wawRemainder)
            }
            // A lexical noun may begin with the same letters as a composed operator
            // (والدة, والدته, بالطو). Keep reviewed original و forms and forms
            // generated from reviewed بال/وال bases; the ordinary ال path follows.
            if (ordered.size < limit && alOperator != "") {
                for (candidate in candidateWordsForPrefix(prefixKey)) {
                    if (ordered.size >= limit) break
                    val identity = suggestionIdentityKey(candidate, Lang.AR)
                    val originalWaw = alOperator == "و" &&
                        isOriginalWawWord(candidate, arabicPoolIdentities, arabicWawOverridesState)
                    val originalNounPrefix = identity in arabicOriginalAlOperatorConfusableKeys
                    if (originalWaw || originalNounPrefix) add(candidate)
                }
                for (base in ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, prefixKey)) {
                    if (ordered.size >= limit) break
                    for (form in listOf(base.word)) {
                        if (ordered.size >= limit) break
                        val identity = suggestionIdentityKey(form, Lang.AR)
                        if (identity in arabicOriginalAlOperatorConfusableKeys && identity.startsWith(prefixKey)) {
                            add(form, functionGeneratedForm = form != base.word)
                        }
                    }
                }
            }
            // Plural سالم under ال/وال/بال/وبال: المؤمنون/المؤمنين,
            // بالمؤمنين/وبالمؤمنين (ين only with ب).
            addPluralSalim(
                (alOperator ?: "") + "ال", alRemainder,
                genitiveYenOnly = (alOperator ?: "").contains("ب"),
            )
            if (alRemainder.isEmpty()) {
                // ال/وال/بال/وبال alone: seven defaults, displaced slot by slot by
                // the personal choices above as he uses them.
                for (form in DEFAULT_AL_SUGGESTIONS) {
                    if (ordered.size >= limit) break
                    add(balYenForm((alOperator ?: "") + form), functionGeneratedForm = true)
                }
                for (stored in candidateWordsForPrefix("ال")) {
                    if (ordered.size >= limit) break
                    add(balYenForm((alOperator ?: "") + stored.trim()), functionGeneratedForm = true)
                }
            } else {
                // Kept stored ال forms (الذي، الآن، proper names, ambiguous)
                // in pool rank order, then generated ال+noun over the pool.
                for (stored in candidateWordsForPrefix("ال" + alRemainder)) {
                    if (ordered.size >= limit) break
                    add(balYenForm((alOperator ?: "") + stored.trim()), functionGeneratedForm = true)
                }
                for (base in candidateWordsForPrefix(alRemainder)) {
                    if (ordered.size >= limit) break
                    addAlComposed(base)
                }
                // Checked ة -> ات plurals stay effective with ال:
                // المسلمات/بالمسلمات/والمؤمنات, no pronoun after ال.
                for (base in ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, alRemainder)) {
                    if (ordered.size >= limit) break
                    val plural = ArabicNounFormPolicy.femininePluralForm(
                        base, arabicTaaMarbutaPluralIdentities,
                    ) ?: continue
                    add(
                        (alOperator ?: "") + "ال" + plural,
                        functionGeneratedForm = true,
                    )
                }
            }
        } else if (wawPrefix && ordered.size < limit) {
            if (wawRemainder.isEmpty()) {
                // و alone (sentence start or after a word): original-و words only,
                // most common first. Saved context و-tokens already took their slots.
                addAll(arabicOriginalWawWords.take(MAX_SUGGESTION_CANDIDATE_WINDOW))
            } else {
                // و + letter: first و is conjunction. Search the remainder over the
                // WHOLE pool and attach و. Original-و words never appear here
                // (وك gives وكتاب, not وكالة); they come through وو, where the
                // remainder itself starts with و and only original-و bases qualify.
                // User-decided inner-original bases lead that path (وولي, ووطى).
                if (wawRemainder.startsWith("و")) {
                    for (base in arabicWawOverridesState.innerOriginal) {
                        if (ordered.size >= limit) break
                        if (suggestionIdentityKey(base, Lang.AR).startsWith(wawRemainder)) {
                            addWawComposed(base)
                        }
                    }
                }
                // Personal recency for the letter after و: his last seven
                // chosen/used words starting with that letter, و prepended,
                // unchanged, in the same order typing the letter alone shows
                // (ك -> كيف first means وك -> وكيف first). Saved context above
                // stays mandatory-first; dictionary fills what remains.
                if (enabled && ordered.size < limit) {
                    val personalBases = (personalRecent + learnedFallbackWords)
                        .distinctBy { suggestionIdentityKey(it, Lang.AR) }
                    var personalAdded = 0
                    for (personalWord in personalBases) {
                        if (ordered.size >= limit || personalAdded >= 7) break
                        val trimmed = personalWord.trim()
                        val identity = suggestionIdentityKey(trimmed, Lang.AR)
                        val base = when {
                            !identity.startsWith("و") -> trimmed
                            // Saved clitic form وكيف: base كيف, no double و.
                            !isOriginalWawWord(trimmed, arabicPoolIdentities, arabicWawOverridesState) ->
                                trimmed.drop(1)
                            // Original-و base only through وو (ووطن).
                            wawRemainder.startsWith("و") -> trimmed
                            else -> continue
                        }
                        if (base.isNotEmpty() &&
                            suggestionIdentityKey(base, Lang.AR).startsWith(wawRemainder) &&
                            addWawComposed(base, personal = true)
                        ) personalAdded++
                    }
                }
                // Bundled continuations deferred from above fill after personal.
                if (previousContextKey != null && ordered.size < limit) {
                    addWawContextAll(staticNextByContext[previousContextKey].orEmpty(), personal = false)
                }
                // Famous bare words first; suffix/pronoun function forms
                // only fill the remaining slots. Context above keeps
                // first priority always.
                val bases = candidateWordsForPrefix(wawRemainder)
                for (base in bases) {
                    if (ordered.size >= limit) break
                    if (isCliticWawForm(base, arabicPoolIdentities, arabicWawOverridesState)) continue
                    addWawComposed(base)
                }
                if (!wawRemainder.startsWith("ب")) {
                    addArabicNounFunctionForms("و", wawRemainder)
                }
                // Plural سالم under و: ومؤمن -> ومؤمنون/ومؤمنين (both).
                if (!wawRemainder.startsWith("و")) {
                    addPluralSalim("و", wawRemainder, genitiveYenOnly = false)
                }
            }
        } else if (baOperator != null && ordered.size < limit) {
            val baRemainder = prefixKey.drop(baOperator.length)
            addArabicNounFunctionForms(baOperator, baRemainder)
            addPluralSalim("ب", baRemainder, genitiveYenOnly = true)
        } else if (ordered.size < limit) {
            val neededSuggestions = (limit - ordered.size).coerceAtLeast(0)
            // حد البحث عند كل حرف: عشرون مرشحة من الإضافة/القاموس
            // تُفحص، وسبع فقط تُعرض. المتعلم والسياق أُضيفا قبل هذا
            // وخارج الحد. الفهرسة بالأحرف الأولى تضيّق قبل الفحص.
            val dictionaryLimit = if (language == Lang.AR) {
                candidateWindow.limitFor(neededSuggestions)
            } else {
                SuggestionSearchPolicy.MAX_CANDIDATES_PER_KEYSTROKE
            }
            // الجاهز بالمقاطع للإنجليزية أيضاً: قائمتا مقطع ما كُتب
            // (قاموس ومورفولوجيا) محسوبة سلفاً في الخلفية، فلا مسح
            // دلو ولا توليد مورفولوجيا عند ضغط الحرف. البحث الحالي
            // احتياط حتى يكتمل البناء الأول أو إعادة البناء فقط.
            val englishReadyPool = if (language == Lang.EN && prefixKey.isNotEmpty()) {
                SegmentReadySuggestions.englishPool(
                    englishWords, prefixKey, arabicPrefixRuleEnabled,
                ) { buildEnglishSegmentIndex(arabicPrefixRuleEnabled) }
            } else {
                null
            }
            val rawIndexedDictionary = if (englishReadyPool != null) {
                englishReadyPool.first
            } else if (language == Lang.AR) {
                candidateWordsForPrefix(prefixKey)
            } else when (language) {
                Lang.TR -> turkishMappedIndex?.candidatesForPrefix(prefixKey)?.take(dictionaryLimit)?.asIterable()
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                Lang.ID -> indonesianMappedIndex?.candidatesForPrefix(prefixKey)?.take(dictionaryLimit)?.asIterable()
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                Lang.KO -> koreanMappedIndex?.candidatesForPrefix(prefixKey)?.take(dictionaryLimit)?.asIterable()
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                Lang.ZH -> chinesePinyinIndex?.topCandidates(dictionaryLimit).orEmpty()
                Lang.JA -> if (prefix.isEmpty()) {
                    japaneseSuggestionIndex?.topCandidates(dictionaryLimit).orEmpty()
                } else {
                    japaneseSuggestionIndex?.suggest(
                        input = prefix,
                        maxSuggestions = dictionaryLimit,
                        learned = emptyMap(),
                        suppressedCandidates = suppressed,
                    ).orEmpty()
                }
                Lang.FR -> frenchDictionary?.candidatesForPrefix(prefixKey, dictionaryLimit)
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                Lang.ES -> spanishDictionary?.candidatesForPrefix(prefixKey, dictionaryLimit)
                    ?: wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
                else -> wordsForPrefix(dictionaryWords, dictionaryIndex, prefixKey, language)
            }
            // تُجمع العشرون مرة واحدة وتُعاد قراءتها، فلا يُعاد مسح
            // الفهرس في فحص الإملاء المشكّل ثم في الإضافة.
            val indexedDictionary = if (language == Lang.AR) {
                rawIndexedDictionary
            } else {
                rawIndexedDictionary.asSequence()
                    .take(SuggestionSearchPolicy.MAX_CANDIDATES_PER_KEYSTROKE)
                    .toList()
            }
            // English morphology functions: attached one-word forms only
            // (cities, writing, bigger, unhappy), each word in its own
            // section and only the functions it actually accepts. Learned
            // and context words were already added above and stay first.
            // Dictionary and generated forms then interleave one-for-one,
            // dictionary first in each round: adding all generated forms
            // first let seven global morphology words fill every slot and
            // suppress matching dictionary words entirely (provide and
            // personal at "p" never appeared), while dictionary-only
            // order would bury a root's derived forms (winner at win,
            // unemployed at une) behind shorter dictionary words.
            // Interleaving keeps both rankings inside the seven. Each
            // source is already capped at twenty scanned candidates, and
            // add() stops at the seven displayed. The 25% rule is applied
            // inside englishMorphologyCandidates and in add(), and add()
            // deduplicates identical forms.
            val englishGenerated = if (englishReadyPool != null) {
                englishReadyPool.second
            } else if (language == Lang.EN && prefixKey.isNotEmpty()) {
                EnglishMorphology.englishMorphologyCandidates(prefixKey, limit, arabicPrefixRuleEnabled)
            } else {
                emptyList()
            }
            // إملاء القاموس المشكّل يسبق صيغة المورفولوجيا المكافئة له بلا
            // تشكيل: café لا تحجبها cafe، وإزالة التكرار بالهوية المنزوعة
            // التشكيل تبقي واحدة منهما فقط ضمن السبعة.
            if (language == Lang.EN && englishGenerated.isNotEmpty()) {
                val generatedByIdentity = englishGenerated.associateBy {
                    suggestionIdentityKey(it, Lang.EN)
                }
                for (candidate in indexedDictionary) {
                    if (ordered.size >= limit) break
                    val generated = generatedByIdentity[suggestionIdentityKey(candidate, Lang.EN)]
                    if (generated != null && generated != candidate) add(candidate)
                }
            }
            val dictionaryCandidates = indexedDictionary.toList()
            for (index in 0 until maxOf(dictionaryCandidates.size, englishGenerated.size)) {
                if (ordered.size >= limit) break
                dictionaryCandidates.getOrNull(index)?.let { add(it) }
                if (ordered.size >= limit) break
                englishGenerated.getOrNull(index)?.let { add(it) }
            }
            // Plural سالم bare (مؤمن -> مؤمنون/مؤمنين) and with ب
            // (بمؤمن -> بمؤمنين, genitive ين only) fill only the slots
            // left after context and the famous bare words.
            if (language == Lang.AR && prefixKey.isNotEmpty() && ordered.size < limit) {
                addPluralSalim("", prefixKey, genitiveYenOnly = false)
                if (prefixKey.startsWith("ب") && prefixKey.length > 2) {
                    addPluralSalim("ب", prefixKey.drop(1), genitiveYenOnly = true)
                }
            }
        }

        // Past-verb suffix function (Arabic): ت، تي، تم، وا، نا are generated
        // from attested past verbs instead of storing every form. Generated
        // forms ONLY fill slots left empty after context, personal and
        // dictionary tiers, so they never displace an original suggestion.
        // Blocked/suppressed/exact-typed filtering happens inside add().
        if (language == Lang.AR && !wawPrefix && !alPrefix && prefixKey.isNotEmpty() && ordered.size < limit) {
            val stems = linkedSetOf<String>()
            for (base in candidateWordsForPrefix(prefixKey)) {
                if (stems.size >= 20) break
                pastVerbStem(base, arabicPoolIdentities)?.let { stems += it }
            }
            for (stem in stems) {
                if (ordered.size >= limit) break
                for (form in pastVerbSuffixForms(stem)) {
                    if (ordered.size >= limit) break
                    add(form)
                }
            }
        }

        // Alif-maqsura function: على/إلى/لدى + attached pronoun (ى becomes ي).
        if (language == Lang.AR && !wawPrefix && !alPrefix && prefixKey.isNotEmpty() && ordered.size < limit) {
            for (form in ArabicAlifMaqsuraPronounPolicy.allForms()) {
                if (ordered.size >= limit) break
                add(form, functionGeneratedForm = true)
            }
        }

        // Attached pronouns are a late fallback: use any base matching the typed
        // fragment, then fill only empty slots with generated forms matching the prefix.
        fun addMatchingNounPronounForms(operatorPrefix: String, typedRoot: String) {
            if (typedRoot.isEmpty() || ordered.size >= limit) return
            for (base in ArabicNounFormPolicy.candidateBases(arabicNounFormIndex, typedRoot)) {
                if (ordered.size >= limit) return
                val exactTaaMarbutaRoot = base.word.endsWith('ة') &&
                    prefixKey == suggestionIdentityKey(operatorPrefix + base.word, Lang.AR)
                val pronounForms = when (operatorPrefix) {
                    "ب" -> ArabicNounFormPolicy.generateBaForms(base, arabicFemininePluralPronounIdentities).drop(1)
                    "وب" -> ArabicNounFormPolicy.generateBaForms(base, arabicFemininePluralPronounIdentities).drop(1).map { "و$it" }
                    "و" -> ArabicNounFormPolicy.generatePronounForms(base, arabicFemininePluralPronounIdentities).map { "و$it" }
                    else -> ArabicNounFormPolicy.generatePronounForms(base, arabicFemininePluralPronounIdentities)
                }
                // ة -> ات plural of the singular base: مسلمة -> مسلمات,
                // with و/ب on the plural itself (ومسلمات/بمسلمات).
                val pluralForm = ArabicNounFormPolicy.femininePluralForm(
                    base, arabicTaaMarbutaPluralIdentities,
                )
                    ?.let { operatorPrefix + it }
                val exactBaseForm = (operatorPrefix + base.word).takeIf { exactTaaMarbutaRoot }
                val forms = listOfNotNull(exactBaseForm, pluralForm) + pronounForms
                for (form in forms) {
                    if (ordered.size >= limit) return
                    add(
                        form,
                        bypassPrefixCheck = exactTaaMarbutaRoot,
                        functionGeneratedForm = true,
                        allowExactTyped = suggestionIdentityKey(form, Lang.AR) == prefixKey &&
                            (form == exactBaseForm || form == pluralForm || form.endsWith('ي')),
                    )
                }
            }
        }

        if (language == Lang.AR && prefixKey.isNotEmpty() && ordered.size < limit) {
            addMatchingNounPronounForms("", prefixKey)
            if (prefixKey.startsWith("و")) {
                addMatchingNounPronounForms("و", prefixKey.drop(1))
            }
            if (baOperator != null) {
                addMatchingNounPronounForms("ب", prefixKey.drop(1))
            }
        }
        // A lone ب remains an ordinary-word query. Recent function forms can
        // only occupy slots left after those ordinary matches have been added.
        if (language == Lang.AR && prefixKey == "ب" && ordered.size < limit) {
            for (recentForm in recentBaFormSuggestions()) {
                if (ordered.size >= limit) break
                add(recentForm, personal = true, functionGeneratedForm = true)
            }
        }
        val sentenceStart = contextWords.isEmpty()
        return ordered.values.take(limit).map { format(SharedSuggestionPolicy.maskText(it), prefix, sentenceStart, language) }
    }

    /**
     * بناء مقاطع الإنجليزية الجاهزة في الخلفية مرة واحدة: مقاطع كل
     * كلمة حتى أربعة أحرف، ولكل مقطع قائمتاه المفضلتان (قاموس
     * مرتب بطول الإكمال كما في الدلو الحالي، ومورفولوجيا بنفس
     * دالتها) بعمق فوق السبعة، فعند ضغط الحرف جلب مباشر فقط.
     */
    internal fun buildEnglishSegmentIndex(
        coverageRule: Boolean,
    ): SegmentReadySuggestions.SegmentIndex {
        val segments = HashSet<String>()
        for (word in englishWords) {
            val identity = suggestionIdentityKey(word, Lang.EN)
            segments += SegmentReadySuggestions.segmentsOf(identity)
        }
        val built = HashMap<String, SegmentReadySuggestions.ReadyPool>(segments.size * 2)
        var segmentIndex = 0
        for (segment in segments) {
            SegmentReadySuggestions.yieldDuringBuild(segmentIndex++)
            if (segment.isEmpty()) continue
            val dictionary = wordsForPrefix(
                englishWords, englishWordsByPrefix, segment, Lang.EN,
            ).take(SegmentReadySuggestions.POOL_DEPTH).toList()
            val morphology = EnglishMorphology.englishMorphologyCandidates(
                segment, SegmentReadySuggestions.POOL_DEPTH, coverageRule,
            )
            if (dictionary.isNotEmpty() || morphology.isNotEmpty()) {
                built[segment] = SegmentReadySuggestions.ReadyPool(dictionary, morphology)
            }
        }
        return SegmentReadySuggestions.SegmentIndex("", built)
    }

    /**
     * الاقتراحات العربية بالدوال: السياق الشخصي أولاً، ثم ما تعلّمه المستخدم، ثم معجم الدوال
     * (أسماء وصفات بسوابقها وضمائرها وجموعها) بالتناوب مع محرك الأفعال ولهجاته المفعّلة.
     */
    private fun suggestArabicFunctional(
        prefix: String,
        beforeWord: String,
        learned: Map<String, Int>,
        enabled: Boolean,
        learnedNextWords: Map<String, Map<String, Int>>,
        learnedRecentNextWords: Map<String, List<String>>,
        learnedRecentWords: List<String>,
        limit: Int,
        suppressedCandidates: Set<String>,
        learnedPrefixWords: List<String>? = null,
    ): List<String> {
        val language = Lang.AR
        // Seven suggestions are enough: never display or search for more.
        val limit = limit.coerceIn(1, 7)
        val lexicon = ArabicFunctionLexicon.current ?: return emptyList()
        val prefixKey = normalizeSuggestionText(prefix, language)
        val literalPrefix = prefix.trim()
        val contextWords = suggestionContextWords(beforeWord, language)
        val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), language) }
        val suppressed = if (suppressedCandidates.isEmpty()) {
            emptySet()
        } else {
            suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        }
        val typedContext = if (contextWords.isEmpty()) {
            emptySet()
        } else {
            contextWords.mapTo(hashSetOf()) { suggestionIdentityKey(it, language) }
        }
        val ordered = linkedMapOf<String, String>()
        val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()

        fun add(candidateText: String, personal: Boolean, directContinuation: Boolean = false): Boolean {
            if (ordered.size >= limit) return false
            val candidate = candidateText.trim()
            if (!isLearnableSuggestionWord(candidate, language)) return false
            if (exclusionPolicy.containsBlockedWord(candidate)) return false
            val identity = suggestionIdentityKey(candidate, language)
            if (identity in suppressed || identity in ordered) return false
            if (prefixKey.isNotEmpty() && (!identity.startsWith(prefixKey) || identity == prefixKey)) return false
            if (directContinuation && identity == previousContextKey) return false
            if (!directContinuation && identity in typedContext) return false
            if (!personal && SharedSuggestionPolicy.containsBlockedWord(candidate)) return false
            if (arabicPrefixRuleEnabled && !personal && prefixKey.isNotEmpty() &&
                !ArabicPrefixCoveragePolicy.covers(literalPrefix, candidate)
            ) return false
            ordered[identity] = candidate
            return true
        }

        // Words the user has actually used come first and are exempt from the
        // 25% rule (personal = true bypasses it in add()).
        // الأخص أولاً: ما كُتب بعد الكلمات نفسها (حتى 7) قبل ما كُتب بعد الأخيرة.
        if (enabled) {
            for (word in longContextWords(contextWords, language, learnedNextWords, learnedRecentNextWords)) {
                if (ordered.size >= limit) break
                add(word, personal = true, directContinuation = true)
            }
        }
        if (enabled && previousContextKey != null) {
            for (word in learnedRecentNextWords[previousContextKey].orEmpty()) {
                if (ordered.size >= limit) break
                add(word, personal = true, directContinuation = true)
            }
            if (ordered.size < limit) {
                val contextCounts = learnedNextWords[previousContextKey]
                if (!contextCounts.isNullOrEmpty()) {
                    if (contextCounts.size == 1) {
                        add(contextCounts.keys.first(), personal = true, directContinuation = true)
                    } else {
                        contextCounts.entries
                            .sortedByDescending { it.value }
                            .forEach { if (ordered.size < limit) add(it.key, personal = true, directContinuation = true) }
                    }
                }
            }
        }
        // Bundled/recorded Arabic context continuations (merged pool + dialects).
        if (ordered.size < limit) {
            if (previousContextKey != null) {
                for (word in arabicNextWordsByContext[previousContextKey].orEmpty()) {
                    if (ordered.size >= limit) break
                    add(word, personal = false, directContinuation = true)
                }
            } else if (contextWords.isEmpty() && prefixKey.isEmpty()) {
                for (word in arabicNextWordsByContext["^"].orEmpty()) {
                    if (ordered.size >= limit) break
                    add(word, personal = false)
                }
            }
        }
        // Default Arabic continuations after a completed word when context slots remain.
        if (prefixKey.isEmpty() && previousContextKey != null && ordered.size < limit) {
            for (word in arabicDefaultContinuations) {
                if (ordered.size >= limit) break
                add(word, personal = false)
            }
        }
        // Personal completions are a prefix tier, never a global filler after a completed word.
        if (enabled && prefixKey.isNotEmpty() && ordered.size < limit) {
            for (word in learnedRecentWords) {
                if (ordered.size >= limit) break
                add(word, personal = true)
            }
            if (ordered.size < limit) {
                for (word in learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty()) {
                    if (ordered.size >= limit) break
                    add(word, personal = true)
                }
            }
            if (ordered.size < limit) {
                // المتعلم خارج حد العشرين وله الأولوية: الأحدث أولاً،
                // ويُفحص كله حتى تمتلئ السبعة قبل بحث الإضافة. القائمة
                // المفهرسة بالبادئة هي نفس التسلسل دون مسح ألف كلمة.
                val candidates = learnedPrefixWords ?: learned.keys.toList().asReversed()
                for (word in candidates) {
                    if (ordered.size >= limit) break
                    add(word, personal = true)
                }
            }
        }
        // إيموجي الكلمة أو الجذر بربط مباشر: اليمن 🇾🇪، ضحك 😂، قلب ❤️.
        // يحجز مكانه من السبعة فلا تزاحمه الكلمات ولا يزاحمها.
        val emojis = if (prefixKey.isNotEmpty()) {
            EmojiKeywordSuggestions.current?.suggestFor(literalPrefix).orEmpty()
        } else {
            emptyList()
        }
        if (prefixKey.isNotEmpty() && ordered.size < limit) {
            val remaining = (limit - ordered.size - emojis.size).coerceAtLeast(0)
            // Search inside the determined function only: ال (and وال/بال/وبال/
            // لل/ولل) accepts only the word itself (noun/masdar), so no verb
            // forms are searched there; original ال-words such as ألماس still
            // come from the lexicon's own-word search.
            val alFunction = AL_OPERATOR_PREFIXES.any { literalPrefix.startsWith(it) }
            // الجاهز بالمقاطع: قائمتا مقطع ما كُتب محسوبة سلفاً في
            // الخلفية، فلا بحث في المعجم ولا توليد أفعال عند ضغط
            // الحرف. البحث الحالي احتياط حتى يكتمل البناء الأول أو
            // إعادة البناء عند تغير اللهجات أو قاعدة الربع فقط.
            val readyPool = SegmentReadySuggestions.arabicPool(
                lexicon, literalPrefix, arabicEnabledDialects, arabicPrefixRuleEnabled,
            )
            val nouns = readyPool?.first
                ?: lexicon.suggest(prefix, remaining, arabicPrefixRuleEnabled)
            val verbs = if (readyPool != null) {
                readyPool.second
            } else if (alFunction) {
                emptyList()
            } else {
                val variants = linkedSetOf(literalPrefix)
                if (literalPrefix.startsWith("ا")) {
                    variants += "أ" + literalPrefix.drop(1)
                    variants += "إ" + literalPrefix.drop(1)
                }
                // صيغ الهمزة تُبحث واحدة واحدة وتتوقف متى امتلأت
                // الحاجة، فلا يُعاد بحث العشرين ثلاث مرات بلا داعٍ.
                buildList {
                    for (variant in variants) {
                        if (size >= remaining) break
                        addAll(
                            VerbSuggestions.suggestVerbCandidates(
                                variant,
                                remaining - size,
                                arabicEnabledDialects,
                            ) { form ->
                                !arabicPrefixRuleEnabled ||
                                    ArabicPrefixCoveragePolicy.covers(literalPrefix, form)
                            },
                        )
                    }
                }
            }
            val max = maxOf(nouns.size, verbs.size)
            for (i in 0 until max) {
                if (ordered.size >= limit - emojis.size) break
                nouns.getOrNull(i)?.let { add(it, personal = false) }
                if (ordered.size < limit - emojis.size) {
                    verbs.getOrNull(i)?.let { add(it, personal = false) }
                }
            }
            // الكلمة المكتوبة كاملة تبقى وحدها في الاقتراحات حتى ينقر
            // عليها أو يضغط مسافة، إذا لم يبقَ إكمال أحق منها: مسلمات
            // بعد التاء الأخيرة تبقى مسلمات. أما أثناء الكتابة المبكرة
            // فلا تزاحم مشتقاتها: مسلم لا يُقترح لأن مسلمة ومسلمون
            // ومسلمين أحق، فإذا وجد إكمال واحد لم تظهر بعينها أبداً
            // ولو بقيت أماكن فارغة. ولا تزيح إيموجي محجوزاً مكانه،
            // ولا تعود كلمة محذوفة أو محظورة بعينها.
            if (ordered.isEmpty() && ordered.size + emojis.size < limit &&
                prefixKey !in suppressed &&
                isLearnableSuggestionWord(literalPrefix, language) &&
                !ArabicWordExclusionPolicyProvider.current().containsBlockedWord(literalPrefix) &&
                !SharedSuggestionPolicy.containsBlockedWord(literalPrefix)
            ) {
                ordered[prefixKey] = literalPrefix
            }
            for (emoji in emojis) {
                if (ordered.size >= limit) break
                if (emoji !in ordered && suggestionIdentityKey(emoji, language) !in suppressed) {
                    ordered[emoji] = emoji
                }
            }
        }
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
        private val AL_OPERATOR_PREFIXES = listOf("وبال", "ولل", "وال", "بال", "لل", "ال")
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        // Three-character buckets keep longer-prefix searches selective without copying buckets.
        private const val MAX_PREFIX_INDEX_LENGTH = 3
        private val ARABIC_STARTERS = listOf("في", "من", "على", "إلى", "أن", "ما", "هذا", "الله", "أنا", "يا", "مع", "هل", "كيف", "لا")

        /** كلمات عامة لكل لغة تملأ الخانات التي لا يملؤها سياق المستخدم. */
        private val GENERAL_STARTERS: Map<Lang, List<String>> = mapOf(
            Lang.AR to ARABIC_STARTERS,
            Lang.EN to listOf("the", "and", "to", "you", "of", "in", "is", "it", "for", "that"),
            Lang.TR to listOf("bir", "bu", "ve", "için", "ne", "çok", "ben", "de", "da", "ile"),
            Lang.ID to listOf("yang", "dan", "di", "ini", "itu", "saya", "tidak", "ke", "dengan", "untuk"),
            Lang.KO to listOf("나는", "그리고", "저는", "오늘", "정말", "우리", "너무", "이제", "그냥", "지금"),
            Lang.FR to listOf("je", "de", "le", "et", "la", "les", "un", "pas", "est", "que"),
            Lang.ES to listOf("de", "que", "el", "la", "en", "no", "un", "por", "con", "es"),
            Lang.ZH to listOf("的", "我", "是", "了", "在", "你", "不", "很", "有", "也"),
            Lang.JA to listOf("の", "に", "は", "を", "が", "で", "と", "も", "です", "ます"),
        )

        /** 25% rule switch (all languages), set from the keyboard setting (off by default for plain engine use). */
        @Volatile internal var arabicPrefixRuleEnabled: Boolean = false

        /** اللهجات المفعّلة لاقتراحات الأفعال، تُضبط من إعدادات اللهجات. */
        @Volatile internal var arabicEnabledDialects: Set<String> = VerbSuggestions.allDialects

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

        /**
         * Load ONLY the opening (main/default) language first, so its suggestions
         * are usable immediately. [load] then loads each other ENABLED language
         * immediately after, one after another; disabled languages never load.
         * Callers run this loader off the input thread.
         */
        internal fun loadInitialWarmup(
            context: Context,
            enabledLanguageIds: Set<String> = emptySet(),
            primaryLanguage: Lang = Lang.AR,
        ): SuggestionEngine {
            val englishFallback = EnglishMorphology.englishAllSuggestionForms()
            val arabicFallback = listOf("انا", "هو", "هي", "نحن", "هذا", "هذه", "كيف", "ماذا", "هل", "من", "نعم", "لا")
            var englishWords = englishFallback
            var englishNextWords: Map<String, List<String>> = emptyMap()
            var arabicWords = arabicFallback
            var arabicNextWords: Map<String, List<String>> = emptyMap()
            var turkishIndex: MappedWordPrefixIndex? = null
            var indonesianIndex: MappedWordPrefixIndex? = null
            var chinesePinyinReader: ChinesePinyinBinaryReader? = null
            var koreanIndex: MappedWordPrefixIndex? = null
            var japaneseIndex: JapaneseSuggestionIndex? = null
            var frenchDictionary: RomanceSuggestionDictionary? = null
            var spanishDictionary: RomanceSuggestionDictionary? = null
            var wawOverrides = ArabicWawOverrides.empty()
            var alNouns: Set<String> = emptySet()
            var pluralSalim: Map<String, Pair<String, String>> = emptyMap()
            var nounPronounBases: List<ArabicNounPronounBase> = emptyList()
            var femininePluralPronounBases: Set<String> = emptySet()
            var soundPluralSingulars: List<String> = emptyList()
            var taaMarbutaPluralBases: Set<String> = emptySet()
            when (primaryLanguage) {
                Lang.AR -> {
                    ArabicFunctionLexicon.install(context)
                    // فهرس مرشحي الأفعال يُجهز هنا في الخلفية، فلا يدفع
                    // أول حرف كلفة بنائه ولا يتزاحم البحث عند النقر.
                    VerbSuggestions.prepareCandidateIndex()
                    arabicWords = readArabicPoolWords(context) ?: readWords(
                        context, "suggestion_words_ar.txt", arabicFallback,
                    ).filter { isSuggestionLanguageText(it, Lang.AR) }
                    // The small static next-words file loads with warmup so a
                    // first-time user has default continuations immediately;
                    // the large corpus map joins in the full load.
                    arabicNextWords = readNextWords(context, "next_words_ar.json")
                    wawOverrides = readArabicWawOverrides(context)
                    alNouns = readArabicAlNouns(context)
                    pluralSalim = readArabicPluralSalim(context)
                    nounPronounBases = readArabicNounPronounBases(context)
                    femininePluralPronounBases = readArabicFemininePluralPronounBases(context)
                    soundPluralSingulars = readArabicSoundPluralSingulars(context)
                    taaMarbutaPluralBases = readArabicTaaMarbutaPluralBases(context)
                }
                Lang.EN -> {
                    // English suggestions are the morphology words only; the
                    // previous bundled English dictionary and next-words are gone.
                    englishWords = englishFallback
                    englishNextWords = emptyMap()
                }
                Lang.TR -> turkishIndex = MappedWordPrefixIndex.openBundled(context, Lang.TR)
                Lang.ID -> indonesianIndex = MappedWordPrefixIndex.openBundled(context, Lang.ID)
                Lang.ZH -> chinesePinyinReader = ChinesePinyinBinaryReader.openBundled(context)
                Lang.KO -> koreanIndex = MappedWordPrefixIndex.openBundled(context, Lang.KO)
                Lang.JA -> japaneseIndex = JapaneseSuggestionIndex.openBundled(context)
                Lang.FR -> frenchDictionary =
                    RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.FR)
                Lang.ES -> spanishDictionary =
                    RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.ES)
            }
            return SuggestionEngine(
                englishWords = englishWords,
                englishNextWords = englishNextWords,
                arabicWords = arabicWords,
                arabicNextWords = arabicNextWords,
                turkishMappedIndex = turkishIndex,
                indonesianMappedIndex = indonesianIndex,
                mappedChinesePinyinReader = chinesePinyinReader,
                koreanMappedIndex = koreanIndex,
                mappedJapaneseSuggestionIndex = japaneseIndex,
                frenchDictionary = frenchDictionary,
                spanishDictionary = spanishDictionary,
                chinesePinyinPackDataAvailable = chinesePinyinReader != null,
                arabicWawOverrides = wawOverrides,
                arabicAlNouns = alNouns,
                arabicPluralSalim = pluralSalim,
                arabicNounPronounBases = nounPronounBases,
                arabicFemininePluralPronounBases = femininePluralPronounBases,
                arabicSoundPluralSingulars = soundPluralSingulars,
                arabicTaaMarbutaPluralBases = taaMarbutaPluralBases,
            )
        }

        /**
         * Loads ONLY [language], completely, for incremental install into the
         * running engine when it is newly enabled. Runs off the input thread;
         * keyboard appearance never waits for this.
         */
        internal fun loadSingleLanguage(context: Context, language: Lang): SuggestionEngine {
            val arabicFallback = listOf("انا", "هو", "هي", "نحن", "هذا", "هذه", "كيف", "ماذا", "هل", "من", "نعم", "لا")
            val englishFallback = EnglishMorphology.englishAllSuggestionForms()
            return when (language) {
                Lang.AR -> {
                    ArabicFunctionLexicon.install(context)
                    // فهرس مرشحي الأفعال يُجهز هنا في الخلفية، فلا يدفع
                    // أول حرف كلفة بنائه ولا يتزاحم البحث عند النقر.
                    VerbSuggestions.prepareCandidateIndex()
                    val dialect = ArabicDialectSuggestions.load(context)
                    val pool = readArabicPoolWords(context)
                    SuggestionEngine(
                        englishWords = englishFallback,
                        englishNextWords = emptyMap(),
                        arabicWords = pool ?: readWords(context, "suggestion_words_ar.txt", arabicFallback)
                            .filter { isSuggestionLanguageText(it, Lang.AR) },
                        arabicNextWords = readNextWords(context, "next_words_ar.json"),
                        arabicCorpusNextWords = readNextWords(context, "next_words_ar_corpus.json"),
                        arabicDialectSuggestions = dialect,
                        arabicCorpusWords = if (pool != null) emptyList() else
                            readWords(context, "suggestion_words_ar_corpus.txt", emptyList())
                                .filter { isLearnableSuggestionWord(it, Lang.AR) }.distinct(),
                        arabicNovelWords = if (pool != null) null else NovelArabicWordShardRepository(
                            openAsset = { asset -> context.assets.open(asset) },
                            listShardAssets = {
                                listOf("novel_words_ar/one", "novel_words_ar/two").flatMap { directory ->
                                    context.assets.list(directory).orEmpty()
                                        .filter { it.endsWith(".txt.gz") }
                                        .sorted()
                                        .map { "$directory/$it" }
                                }
                            },
                        ),
                        arabicWawOverrides = readArabicWawOverrides(context),
                        arabicAlNouns = readArabicAlNouns(context),
                        arabicPluralSalim = readArabicPluralSalim(context),
                        arabicNounPronounBases = readArabicNounPronounBases(context),
                        arabicFemininePluralPronounBases =
                            readArabicFemininePluralPronounBases(context),
                        arabicSoundPluralSingulars = readArabicSoundPluralSingulars(context),
                        arabicTaaMarbutaPluralBases = readArabicTaaMarbutaPluralBases(context),
                    )
                }
                Lang.EN -> SuggestionEngine(
                    englishWords = englishFallback,
                    englishNextWords = emptyMap(),
                    arabicWords = arabicFallback,
                    arabicNextWords = emptyMap(),
                )
                else -> loadInitialWarmup(context, setOf(language.id), language)
            }
        }

        internal fun load(
            context: Context,
            arabicDialectSuggestions: ArabicDialectSuggestions,
            enabledLanguageIds: Set<String> = emptySet(),
            optionalSuggestionSource: SuggestionEngine? = null,
            primaryLanguage: Lang = Lang.AR,
        ): SuggestionEngine {
            val arabicFallback = listOf("انا", "هو", "هي", "نحن", "هذا", "هذه", "كيف", "ماذا", "هل", "من", "نعم", "لا")
            val englishFallback = EnglishMorphology.englishAllSuggestionForms()
            // Sequential and immediate: opening language first, then each other
            // ENABLED language one after another with no idle delay. Disabled
            // languages are never loaded. Empty set = legacy: Arabic+English.
            val enabled = enabledLanguageIds.ifEmpty { setOf(Lang.AR.id, Lang.EN.id) }
            fun isEnabled(language: Lang) = language == primaryLanguage || language.id in enabled
            val loadOrder = (listOf(primaryLanguage) +
                enabled.mapNotNull { id -> Lang.values().firstOrNull { it.id == id } })
                .distinct().filter { isEnabled(it) }
            val optionalLanguageIds = LanguagePackActivationPolicy.optionalLanguageIds.toSet()
            val reusableOptionalIds = optionalLanguageIds.filterTo(linkedSetOf()) { id ->
                id in enabled &&
                    optionalSuggestionSource?.hasOptionalLanguageSuggestions(Lang.fromId(id)) == true
            }
            // Reuse word lists the warmup already read instead of re-reading assets.
            val warmupArabic = optionalSuggestionSource?.bundledArabicWords()
                ?.takeIf { it.size > arabicFallback.size }
            val warmupEnglish = optionalSuggestionSource?.bundledEnglishWords()
                ?.takeIf { it.size > englishFallback.size }
            var englishWords: List<String> = englishFallback
            var englishNext: Map<String, List<String>> = emptyMap()
            var prebuiltPool: List<String>? = null
            var arabicWords: List<String> = arabicFallback
            var arabicCorpusWords: List<String> = emptyList()
            var arabicNext: Map<String, List<String>> = emptyMap()
            var corpusNext: Map<String, List<String>> = emptyMap()
            var turkishIndex: MappedWordPrefixIndex? = null
            var indonesianIndex: MappedWordPrefixIndex? = null
            var chinesePinyinReader: ChinesePinyinBinaryReader? = null
            var koreanIndex: MappedWordPrefixIndex? = null
            var japaneseIndex: JapaneseSuggestionIndex? = null
            var frenchDictionary: RomanceSuggestionDictionary? = null
            var spanishDictionary: RomanceSuggestionDictionary? = null
            var wawOverrides = ArabicWawOverrides.empty()
            var alNouns: Set<String> = emptySet()
            var pluralSalim: Map<String, Pair<String, String>> = emptyMap()
            var nounPronounBases: List<ArabicNounPronounBase> = emptyList()
            var femininePluralPronounBases: Set<String> = emptySet()
            var soundPluralSingulars: List<String> = emptyList()
            var taaMarbutaPluralBases: Set<String> = emptySet()
            for (language in loadOrder) {
                when (language) {
                    Lang.AR -> {
                        ArabicFunctionLexicon.install(context)
                        // فهرس مرشحي الأفعال يُجهز هنا في الخلفية، فلا يدفع
                        // أول حرف كلفة بنائه ولا يتزاحم البحث عند النقر.
                        VerbSuggestions.prepareCandidateIndex()
                        prebuiltPool = warmupArabic ?: readArabicPoolWords(context)
                        arabicWords = prebuiltPool ?: readWords(context, "suggestion_words_ar.txt", arabicFallback)
                            .filter { isSuggestionLanguageText(it, Lang.AR) }
                        arabicCorpusWords = if (prebuiltPool != null) emptyList() else
                            readWords(context, "suggestion_words_ar_corpus.txt", emptyList())
                                .filter { isLearnableSuggestionWord(it, Lang.AR) }.distinct()
                        arabicNext = readNextWords(context, "next_words_ar.json")
                        corpusNext = readNextWords(context, "next_words_ar_corpus.json")
                        wawOverrides = readArabicWawOverrides(context)
                        alNouns = readArabicAlNouns(context)
                        pluralSalim = readArabicPluralSalim(context)
                        nounPronounBases = readArabicNounPronounBases(context)
                    femininePluralPronounBases = readArabicFemininePluralPronounBases(context)
                    soundPluralSingulars = readArabicSoundPluralSingulars(context)
                    taaMarbutaPluralBases = readArabicTaaMarbutaPluralBases(context)
                    }
                    Lang.EN -> {
                        englishWords = warmupEnglish ?: englishFallback
                        englishNext = emptyMap()
                    }
                    Lang.TR -> if (Lang.TR.id !in reusableOptionalIds)
                        turkishIndex = runCatching { MappedWordPrefixIndex.openBundled(context, Lang.TR) }.getOrNull()
                    Lang.ID -> if (Lang.ID.id !in reusableOptionalIds)
                        indonesianIndex = runCatching { MappedWordPrefixIndex.openBundled(context, Lang.ID) }.getOrNull()
                    Lang.ZH -> if (Lang.ZH.id !in reusableOptionalIds)
                        chinesePinyinReader = runCatching { ChinesePinyinBinaryReader.openBundled(context) }.getOrNull()
                    Lang.KO -> if (Lang.KO.id !in reusableOptionalIds)
                        koreanIndex = runCatching { MappedWordPrefixIndex.openBundled(context, Lang.KO) }.getOrNull()
                    Lang.JA -> if (Lang.JA.id !in reusableOptionalIds)
                        japaneseIndex = runCatching { JapaneseSuggestionIndex.openBundled(context) }.getOrNull()
                    Lang.FR -> if (Lang.FR.id !in reusableOptionalIds)
                        frenchDictionary = runCatching {
                            RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.FR)
                        }.getOrNull()
                    Lang.ES -> if (Lang.ES.id !in reusableOptionalIds)
                        spanishDictionary = runCatching {
                            RomanceLanguagePackManager.readBundledSuggestionDictionary(context, Lang.ES)
                        }.getOrNull()
                }
            }
            val engine = SuggestionEngine(
                englishWords = englishWords,
                englishNextWords = englishNext,
                arabicWords = arabicWords,
                arabicNextWords = arabicNext,
                arabicCorpusNextWords = corpusNext,
                arabicDialectSuggestions = if (isEnabled(Lang.AR)) arabicDialectSuggestions
                    else ArabicDialectSuggestions.empty(),
                arabicCorpusWords = arabicCorpusWords,
                arabicNovelWords = if (prebuiltPool != null || !isEnabled(Lang.AR)) null
                    else NovelArabicWordShardRepository(
                        openAsset = { asset -> context.assets.open(asset) },
                        listShardAssets = {
                            listOf("novel_words_ar/one", "novel_words_ar/two").flatMap { directory ->
                                context.assets.list(directory).orEmpty()
                                    .filter { it.endsWith(".txt.gz") }
                                    .sorted()
                                    .map { "$directory/$it" }
                            }
                        },
                    ),
                turkishWords = emptyList(),
                indonesianWords = emptyList(),
                mappedChinesePinyinReader = chinesePinyinReader,
                koreanWords = emptyList(),
                mappedJapaneseSuggestionIndex = japaneseIndex,
                frenchDictionary = frenchDictionary,
                spanishDictionary = spanishDictionary,
                chinesePinyinPackDataAvailable = chinesePinyinReader != null,
                turkishMappedIndex = turkishIndex,
                indonesianMappedIndex = indonesianIndex,
                koreanMappedIndex = koreanIndex,
                arabicWawOverrides = wawOverrides,
                arabicAlNouns = alNouns,
                arabicPluralSalim = pluralSalim,
                arabicNounPronounBases = nounPronounBases,
                arabicFemininePluralPronounBases = femininePluralPronounBases,
                arabicSoundPluralSingulars = soundPluralSingulars,
                arabicTaaMarbutaPluralBases = taaMarbutaPluralBases,
            )
            if (optionalSuggestionSource != null && reusableOptionalIds.isNotEmpty()) {
                engine.installOptionalLanguageSuggestionsFrom(optionalSuggestionSource, reusableOptionalIds)
            }
            return engine
        }

        /** The one prebuilt Arabic pool, or null when the asset is absent/empty. */
        private fun readArabicPoolWords(context: Context): List<String>? =
            readWords(context, "suggestion_words_ar_pool.txt", emptyList())
                .filter { isSuggestionLanguageText(it, Lang.AR) }
                .takeIf { it.isNotEmpty() }

        /** User-decided و classification overrides; empty when the asset is absent. */
        private fun readArabicWawOverrides(context: Context): ArabicWawOverrides = runCatching {
            val original = linkedSetOf<String>()
            val both = linkedSetOf<String>()
            val innerOriginal = mutableListOf<String>()
            val clitic = linkedSetOf<String>()
            context.assets.open("waw_original_overrides.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val parts = line.trim().split("\t")
                    if (parts.size != 2 || parts[0].startsWith("#")) return@forEach
                    when (parts[1].trim()) {
                        "original" -> original += suggestionIdentityKey(parts[0].trim(), Lang.AR)
                        "both" -> both += suggestionIdentityKey(parts[0].trim(), Lang.AR)
                        "inner-original" -> innerOriginal += parts[0].trim()
                        "clitic" -> clitic += suggestionIdentityKey(parts[0].trim(), Lang.AR)
                    }
                }
            }
            ArabicWawOverrides(original, both, innerOriginal, clitic)
        }.getOrDefault(ArabicWawOverrides.empty())

        /** Attested noun bases for the ال-function; empty when absent. */
        private fun readArabicAlNouns(context: Context): Set<String> = runCatching {
            context.assets.open("arabic_al_nouns.txt").bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() }
                    .mapTo(linkedSetOf()) { suggestionIdentityKey(it, Lang.AR) }
            }
        }.getOrDefault(emptySet())

        /** Accepted bases are line indexes into the sole lexical source, never a second word list. */
        private fun readArabicNounPronounBases(context: Context): List<ArabicNounPronounBase> = runCatching {
            val sourceRoots = context.assets.open("arabic_al_nouns.txt").bufferedReader().useLines { lines ->
                lines.map(String::trim).filter(String::isNotEmpty).toList()
            }
            context.assets.open("arabic_noun_form_base_indices.tsv").bufferedReader().useLines { lines ->
                lines.mapNotNull { ArabicNounFormPolicy.parseSourceIndexLine(it, sourceRoots) }
                    .distinctBy { suggestionIdentityKey(it.word, Lang.AR) }
                    .toList()
            }
        }.getOrDefault(emptyList())

        /** Collected non-rational feminine plurals accepting pronouns. */
        private fun readArabicFemininePluralPronounBases(context: Context): Set<String> =
            runCatching {
                context.assets.open("arabic_feminine_plural_pronoun_bases.txt")
                    .bufferedReader().useLines { lines ->
                        lines.map(String::trim)
                            .filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
                    }
            }.getOrDefault(emptySet())

        /** Singular of every masculine/feminine sound plural. */
        private fun readArabicSoundPluralSingulars(context: Context): List<String> =
            runCatching {
                context.assets.open("arabic_sound_plural_singulars.txt")
                    .bufferedReader().useLines { lines ->
                        lines.map(String::trim)
                            .filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
                    }
            }.getOrDefault(emptyList())

        /** ة singulars checked to accept the ات plural. */
        private fun readArabicTaaMarbutaPluralBases(context: Context): Set<String> =
            runCatching {
                context.assets.open("arabic_taa_marbuta_plural_bases.txt")
                    .bufferedReader().useLines { lines ->
                        lines.map(String::trim)
                            .filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
                    }
            }.getOrDefault(emptySet())

        /** Classified سالم singulars -> (ون, ين); empty when absent. */
        private fun readArabicPluralSalim(context: Context): Map<String, Pair<String, String>> = runCatching {
            val result = linkedMapOf<String, Pair<String, String>>()
            context.assets.open("arabic_plural_salim.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val parts = line.trim().split("\t")
                    if (parts.size == 3 && parts.none { it.isBlank() }) {
                        result[suggestionIdentityKey(parts[0].trim(), Lang.AR)] =
                            parts[1].trim() to parts[2].trim()
                    }
                }
            }
            result
        }.getOrDefault(emptyMap())

        private fun readWords(context: Context, asset: String, fallback: List<String>): List<String> = runCatching {
            context.assets.open(asset).bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() && !SharedSuggestionPolicy.containsBlockedWord(it) }.toList()
            }
        }.getOrDefault(fallback)

        /** Streaming parse: never materializes the whole (3.7MB) JSON text/tree. */
        private fun readNextWords(context: Context, asset: String): Map<String, List<String>> = runCatching {
            context.assets.open(asset).use { stream ->
                JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    val result = linkedMapOf<String, List<String>>()
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                            reader.skipValue()
                            continue
                        }
                        val values = mutableListOf<String>()
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() == JsonToken.STRING) {
                                val value = reader.nextString()
                                if (!SharedSuggestionPolicy.containsBlockedWord(value)) values += value
                            } else {
                                reader.skipValue()
                            }
                        }
                        reader.endArray()
                        if (!SharedSuggestionPolicy.containsBlockedWord(key)) result[key] = values
                    }
                    reader.endObject()
                    result
                }
            }
        }.getOrDefault(emptyMap())

        internal fun defaultForTests(
            dialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty(),
            corpusNextWords: Map<String, List<String>> = emptyMap(),
            arabicCorpusWords: List<String> = emptyList(),
            englishWords: List<String> = EnglishMorphology.englishAllSuggestionForms(),
            englishNextWords: Map<String, List<String>> = emptyMap(),
            novelArabicWords: NovelArabicWordShardRepository? = null,
            arabicWords: List<String> = listOf("انا", "أريد", "أحتاج", "أحب", "أذهب", "أدرس", "أعمل", "بخير", "اليوم", "هذا", "هذه", "كيف", "ماذا", "هل", "نعم", "لا"),
            arabicNextWords: Map<String, List<String>> = mapOf(
                "^" to listOf("انا", "هذا", "هذه", "كيف", "ماذا"),
                "انا" to listOf("بخير", "أريد", "أحب", "أحتاج", "أعمل"),
                "شكرا لك" to listOf("جزيلا", "كثيرا", "علي", "يا"),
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
            mappedChinesePinyinReader: ChinesePinyinBinaryReader? = null,
            mappedJapaneseSuggestionIndex: JapaneseSuggestionIndex? = null,
            turkishMappedIndex: MappedWordPrefixIndex? = null,
            indonesianMappedIndex: MappedWordPrefixIndex? = null,
            koreanMappedIndex: MappedWordPrefixIndex? = null,
            arabicWawOverrides: ArabicWawOverrides = ArabicWawOverrides.empty(),
            arabicAlNouns: Set<String> = emptySet(),
            arabicPluralSalim: Map<String, Pair<String, String>> = emptyMap(),
            arabicNounPronounBases: List<ArabicNounPronounBase> = emptyList(),
            arabicFemininePluralPronounBases: Set<String> = emptySet(),
            arabicSoundPluralSingulars: List<String> = emptyList(),
            arabicTaaMarbutaPluralBases: Set<String> = emptySet(),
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
            chinesePinyinRecords = chinesePinyinRecords,
            koreanWords = koreanWords,
            japaneseReadingRecords = japaneseReadingRecords,
            frenchWords = frenchWords,
            spanishWords = spanishWords,
            frenchDictionary = frenchDictionary,
            spanishDictionary = spanishDictionary,
            mappedChinesePinyinReader = mappedChinesePinyinReader,
            mappedJapaneseSuggestionIndex = mappedJapaneseSuggestionIndex,
            turkishMappedIndex = turkishMappedIndex,
            indonesianMappedIndex = indonesianMappedIndex,
            koreanMappedIndex = koreanMappedIndex,
            arabicWawOverrides = arabicWawOverrides,
            arabicAlNouns = arabicAlNouns.mapTo(linkedSetOf()) { suggestionIdentityKey(it, Lang.AR) },
            arabicPluralSalim = arabicPluralSalim.mapKeys { suggestionIdentityKey(it.key, Lang.AR) },
            arabicNounPronounBases = arabicNounPronounBases,
            arabicFemininePluralPronounBases = arabicFemininePluralPronounBases,
            arabicSoundPluralSingulars = arabicSoundPluralSingulars,
            arabicTaaMarbutaPluralBases = arabicTaaMarbutaPluralBases,
        )

        private fun buildArabicSuggestionPool(
            mainWords: List<String>,
            corpusWords: List<String>,
            dialectWords: List<String>,
            novelWords: List<String>,
            nounIndex: ArabicNounFormIndex,
            alNounIdentities: Set<String>,
            wawOverrides: ArabicWawOverrides,
            masculineSoundPluralFormIdentities: Set<String>,
            feminineSoundPluralFormIdentities: Set<String>,
        ): List<String> {
            val rootsAndSources = mergeArabicPoolWords(
                mainWords,
                corpusWords,
                dialectWords,
                novelWords,
                ArabicNounFormPolicy.generateSuggestionForms(nounIndex.bases),
            )
            val sourceIdentities = rootsAndSources.mapTo(hashSetOf()) {
                suggestionIdentityKey(it, Lang.AR)
            }
            return filterArabicFunctionForms(
                rootsAndSources,
                sourceIdentities,
                nounIndex,
                alNounIdentities,
                wawOverrides,
                masculineSoundPluralFormIdentities,
                feminineSoundPluralFormIdentities,
            )
        }

        private fun filterArabicFunctionForms(
            words: List<String>,
            sourceIdentities: Set<String>,
            nounIndex: ArabicNounFormIndex,
            alNounIdentities: Set<String>,
            wawOverrides: ArabicWawOverrides,
            masculineSoundPluralFormIdentities: Set<String>,
            feminineSoundPluralFormIdentities: Set<String>,
        ): List<String> = words.filterNot { word ->
            (suggestionIdentityKey(word, Lang.AR).contains("اا") && word.none { it == 'أ' || it == 'إ' || it == 'آ' }) ||
            isArabicFunctionDerivedForm(
                word,
                sourceIdentities,
                nounIndex,
                alNounIdentities,
                wawOverrides,
                masculineSoundPluralFormIdentities,
                feminineSoundPluralFormIdentities,
            )
        }

        private fun isArabicFunctionDerivedForm(
            word: String,
            poolIdentities: Set<String>,
            nounIndex: ArabicNounFormIndex,
            alNounIdentities: Set<String>,
            wawOverrides: ArabicWawOverrides,
            masculineSoundPluralFormIdentities: Set<String>,
            feminineSoundPluralFormIdentities: Set<String>,
        ): Boolean {
            val identity = suggestionIdentityKey(word, Lang.AR)
            if (ArabicNounFormPolicy.isForbiddenMasculineSoundPluralForm(
                    identity,
                    masculineSoundPluralFormIdentities,
                )
            ) return true
            if (ArabicNounFormPolicy.isForbiddenFeminineSoundPluralForm(
                    identity,
                    feminineSoundPluralFormIdentities,
                )
            ) return true
            if (identity in nounIndex.baseIdentities || identity in alNounIdentities) return false
            fun isAttachedSourceStem(stem: String): Boolean =
                stem in nounIndex.attachedStemIdentities ||
                    stem in alNounIdentities ||
                    (stem.endsWith("ت") && stem.dropLast(1) + "ة" in alNounIdentities)

            for (prefix in listOf("ال", "وال", "بال", "وبال")) {
                if (!identity.startsWith(prefix)) continue
                val remainder = identity.drop(prefix.length)
                if (remainder in alNounIdentities && remainder in poolIdentities) return true
                if (ArabicNounFormPolicy.pronounSuffixes.any { suffix ->
                        remainder.endsWith(suffix) &&
                            isAttachedSourceStem(remainder.dropLast(suffix.length))
                    }
                ) return true
            }

            for (prefix in listOf("ب", "وب")) {
                if (identity.startsWith(prefix) && identity.drop(prefix.length) in nounIndex.baseIdentities) return true
            }

            for (prefix in listOf("", "و", "ب", "وب")) {
                if (!identity.startsWith(prefix)) continue
                val remainder = identity.drop(prefix.length)
                for (suffix in ArabicNounFormPolicy.pronounSuffixes) {
                    if (remainder.endsWith(suffix) &&
                        isAttachedSourceStem(remainder.dropLast(suffix.length))
                    ) return true
                }
            }

            return isCliticWawForm(word, poolIdentities, wawOverrides)
        }

        /** One pool from every bundled Arabic word source, earliest occurrence wins. */
        private fun mergeArabicPoolWords(vararg sources: List<String>): List<String> {
            val seen = hashSetOf<String>()
            return sources.asSequence().flatten()
                .map { it.trim() }
                .filter { it.isNotEmpty() && isLearnableSuggestionWord(it, Lang.AR) }
                .filterNot(SharedSuggestionPolicy::containsBlockedWord)
                .filter { seen.add(suggestionIdentityKey(it, Lang.AR)) }
                .toList()
        }

        /** One next-words map from every bundled Arabic transition source, in source order. */
        private fun mergeArabicNextWords(
            vararg sources: Map<String, List<String>>,
        ): Map<String, List<String>> {
            val merged = linkedMapOf<String, MutableList<String>>()
            val seenByContext = hashMapOf<String, MutableSet<String>>()
            sources.forEach { source ->
                source.forEach { (context, candidates) ->
                    val seen = seenByContext.getOrPut(context) { hashSetOf() }
                    val target = merged.getOrPut(context) { mutableListOf() }
                    candidates.forEach { candidate ->
                        if (seen.add(suggestionIdentityKey(candidate, Lang.AR))) target += candidate
                    }
                }
            }
            return merged
        }

        /**
         * Sentence starters first, then followers ranked by how often they
         * follow any word in the bundled data: the automatic suggestions a
         * new user sees after every word until personal context replaces them.
         */
        private fun defaultContinuations(
            nextByContext: Map<String, List<String>>,
            language: Lang,
        ): List<String> {
            val frequency = linkedMapOf<String, Int>()
            val display = linkedMapOf<String, String>()
            nextByContext.forEach { (context, candidates) ->
                candidates.forEach { candidate ->
                    val identity = suggestionIdentityKey(candidate, language)
                    if (identity.isBlank()) return@forEach
                    display.putIfAbsent(identity, candidate)
                    // Sentence starters count double: they continue anywhere.
                    frequency[identity] = (frequency[identity] ?: 0) + if (context == "^") 2 else 1
                }
            }
            return frequency.entries
                .sortedByDescending { it.value }
                .take(DEFAULT_CONTINUATION_LIMIT)
                .mapNotNull { display[it.key] }
        }

        private const val DEFAULT_CONTINUATION_LIMIT = 48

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
            // Buckets remain private mutable lists exposed only as read-only views.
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

/**
 * User-decided و classification (waw_original_overrides.txt, decided 2026-12-16):
 * [original] identities whose و is original (the reviewed certain list plus
 * وقائي/وئام/وسائط and friends), [both] identities that are original AND
 * و+base (وزر), [innerOriginal] base words whose و is original inside a
 * و+base form (وولي, ووطى, وواثقة, ووحده, وواصلوا), and [clitic] identities
 * the user ruled conjunction-و (وعاونهم, وضحاها, ويعاون...).
 * Classification only; suggestions still come from the one Arabic pool.
 */
internal data class ArabicWawOverrides(
    val original: Set<String> = emptySet(),
    val both: Set<String> = emptySet(),
    val innerOriginal: List<String> = emptyList(),
    val clitic: Set<String> = emptySet(),
) {
    companion object {
        fun empty(): ArabicWawOverrides = ArabicWawOverrides()
    }
}

/**
 * True when [remainder] (a و-word without its و) is itself a meaningful word
 * or an inflected form of one: standalone, ال+اسم, word+pronoun (ه/ها/هم/ك/
 * كم/نا/ني/ي and dialect ش, e.g. بركاته, سلامه, بينش), noun suffixes
 * (ات/ون/ين/ان/ة/ية), past-verb suffixes (وا/تم/تي/ت/نا, e.g. عاونهم via
 * عاون), or a present-tense form (ي/ت/ن + stem, e.g. يضحكوا). Such a و is
 * conjunction, never original: وبركاته and وعاونهم must not surface at و alone.
 */
internal fun wawRemainderIsMeaningful(remainder: String, poolIdentities: Set<String>): Boolean {
    if (remainder.length < 2) return remainder in poolIdentities
    if (remainder in poolIdentities) return true
    if (remainder.startsWith("ال") && remainder.length > 3) return true
    val suffixes = listOf(
        "هما", "كما", "هم", "هن", "ها", "كم", "كن", "نا", "ني",
        "ات", "ون", "ين", "ان", "ية", "وا", "تم", "تن", "تي",
        "ه", "ك", "ي", "ش", "ة", "ت",
    )
    for (suffix in suffixes) {
        if (!remainder.endsWith(suffix)) continue
        val stem = remainder.dropLast(suffix.length)
        if (stem.length >= 2 && (stem in poolIdentities || stem + "ة" in poolIdentities)) return true
    }
    // Present tense: ي/ت/ن + stem (possibly itself suffixed), e.g. يضحك, يضحكوا.
    if (remainder[0] in "يتن" && remainder.length >= 4) {
        val stem = remainder.drop(1)
        if (stem in poolIdentities) return true
        for (suffix in listOf("وا", "ون", "ين", "ان", "ه", "ها", "هم", "ك", "كم", "نا", "ني", "ش")) {
            if (stem.endsWith(suffix) && stem.dropLast(suffix.length) in poolIdentities) return true
        }
    }
    return false
}

/** True when [word]'s leading و belongs to the word itself, not conjunction. */
internal fun isOriginalWawWord(
    word: String,
    poolIdentities: Set<String>,
    overrides: ArabicWawOverrides,
): Boolean {
    val identity = suggestionIdentityKey(word, Lang.AR)
    if (!identity.startsWith("و") || identity.length < 2) return false
    if (identity in overrides.clitic) return false
    if (identity in overrides.original || identity in overrides.both) return true
    return !wawRemainderIsMeaningful(identity.drop(1), poolIdentities)
}

/** True when [word] is stored as و + a meaningful word (a conjunction form). */
internal fun isCliticWawForm(
    word: String,
    poolIdentities: Set<String>,
    overrides: ArabicWawOverrides,
): Boolean {
    val identity = suggestionIdentityKey(word, Lang.AR)
    if (!identity.startsWith("و") || identity.length < 2) return false
    if (identity in overrides.original || identity in overrides.both) return false
    if (identity in overrides.clitic) return true
    return wawRemainderIsMeaningful(identity.drop(1), poolIdentities)
}

/**
 * Past-verb stem for the suffix function, conservatively: [word] must be an
 * attested suffixed past form (فعلت/فعلتي/فعلتم/فعلوا/فعلنا) whose stem is
 * itself a pool word, or a bare stem with an attested suffixed form in the
 * pool. Ambiguous words generate nothing.
 */
internal fun pastVerbStem(word: String, poolIdentities: Set<String>): String? {
    val identity = suggestionIdentityKey(word, Lang.AR)
    for (suffix in listOf("تي", "تم", "وا", "نا", "ت")) {
        if (identity.endsWith(suffix) && identity.length > suffix.length + 1) {
            val stem = identity.dropLast(suffix.length)
            if (stem in poolIdentities) return word.trim().dropLast(suffix.length)
        }
    }
    // Bare stem: only when a suffixed form is attested (فعل -> فعلت exists).
    if (identity.length >= 3 && listOf("ت", "وا", "نا").any { identity + it in poolIdentities }) {
        return word.trim()
    }
    return null
}

/** فعلت، فعلتي، فعلتم، فعلوا (ألف الوقاية)، فعلنا — in the user's order. */
internal fun pastVerbSuffixForms(stem: String): List<String> {
    val base = stem.trim()
    if (base.isEmpty()) return emptyList()
    // دعا/مشى + وا -> دعوا/مشوا, never دعاوا.
    val waForm = if (base.endsWith("ا") || base.endsWith("ى")) base.dropLast(1) + "وا" else base + "وا"
    return listOf(base + "ت", base + "تي", base + "تم", waForm, base + "نا")
}

/** Seven defaults at ال alone, replaced gradually by the user's choices. */
internal val DEFAULT_AL_SUGGESTIONS = listOf(
    "اليوم", "السلام", "الذهاب", "القراءة", "القهوة", "اللغة", "السفر",
)

// Prepositions, particles, pronouns and adverbs: ال never attaches to these.
private val ARABIC_NON_NOUN_FOR_AL = setOf(
    "في", "علي", "الى", "الي", "من", "عن", "لدى", "عند", "بين", "بعد", "قبل",
    "فوق", "تحت", "امام", "امام", "خلف", "وراء", "دون", "غير", "سوى", "نحو",
    "ضد", "مع", "منذ", "حتى", "اذا", "اذا", "اذ", "ما", "لا", "لم", "لن",
    "ان", "ان", "ان", "كان", "ليس", "هو", "هي", "انا", "انا", "نحن", "هم",
    "هن", "انت", "انت", "انتم", "هذا", "هذه", "ذلك", "تلك", "كيف", "ماذا",
    "هل", "نعم", "ثم", "او", "او", "بل", "لكن", "لعل", "ليت", "كل", "اي",
    "اي", "ذو", "ذات", "لما", "كلما", "بينما", "حيث", "لدى", "لدن", "عسى",
    "كاد", "اصبح", "اصبح", "ظل", "بات", "صار", "مازال", "لايزال", "يكون",
    "تكون", "اكون", "نكون", "يذهب", "تذهب", "اذهب", "يكتب", "تكتب", "اكتب",
)

// Final ه that belongs to the root, not ة: الوجه، الفقه، المياه، التنويه.
private val ARABIC_ROOT_HA_FOR_AL = setOf(
    "الله", "وجه", "فقه", "مياه", "فواكه", "تنويه", "تشبيه", "توجيه",
    "توجه", "تنزه", "ترفه", "كاراتيه", "شاليه", "مألوه", "لثه", "خوه",
)

/**
 * True when [word] is a noun ال may attach to. Attested bases (a stored ال
 * form existed and was deleted for the function) qualify outright; other
 * words must show a noun pattern (ة/ات/ية, فاعل, فعال, فعيل, مفعل, مصدر
 * patterns) and must not be a verb form or a preposition/particle.
 * Conservative: ambiguous words generate nothing.
 */
internal fun isArabicNounForAl(
    word: String,
    alNounIdentities: Set<String>,
    poolIdentities: Set<String>,
): Boolean {
    // Final ه is ة in dialect spelling (سلامه = سلامة): pattern-check as ة.
    val identity = suggestionIdentityKey(word, Lang.AR)
        .let { if (it.endsWith("ه")) it.dropLast(1) + "ة" else it }
    if (identity.length < 2) return false
    if (identity in alNounIdentities) return true
    if (identity in ARABIC_NON_NOUN_FOR_AL) return false
    if (identity.startsWith("ال") || identity.startsWith("و")) return false
    // Present-tense verb: ي/ت/ن/ا + a stem that is itself a pool word.
    if (identity[0] in "يتن" && identity.length >= 4 &&
        identity.drop(1) in poolIdentities &&
        !identity.endsWith("ة")
    ) return false
    // Attested past-verb form (فعلت/فعلوا...) is a verb, not a noun.
    if (pastVerbStem(word, poolIdentities) != null &&
        !identity.endsWith("ة") && !identity.endsWith("ات")
    ) return false
    return identity.endsWith("ة") || identity.endsWith("ات") ||
        identity.endsWith("ية") || identity.endsWith("ون") ||
        identity.endsWith("ين") ||
        (identity.length == 4 && identity[1] == 'ا') || // فاعل: كاتب، عالم
        (identity.length == 4 && identity[2] == 'ا') || // فعال: كتاب، سلام
        (identity.length == 4 && identity[2] == 'ي') || // فعيل: كريم، جميل
        (identity.length >= 4 && identity[0] == 'م') || // مفعل: مكتب، منزل
        identity.startsWith("است") || identity.startsWith("ان") && identity.length >= 5 ||
        identity.startsWith("ت") && identity.length == 5 && identity[3] == 'ي' // تفعيل: تعليم
}

/**
 * (و/ب)ال + noun, exactly as displayed/inserted. A final ه becomes ة because
 * a pronoun cannot follow ال (السلامه -> السلامة), except root-ه words
 * (الوجه، الفقه، المياه) which keep their ه.
 */
internal fun alComposedForm(base: String, operator: String): String {
    val trimmed = base.trim()
    val noun = if (trimmed.endsWith("ه") &&
        suggestionIdentityKey(trimmed, Lang.AR) !in ARABIC_ROOT_HA_FOR_AL
    ) trimmed.dropLast(1) + "ة" else trimmed
    return operator + "ال" + noun
}

internal fun corpusContext(text: String): List<String> {
    val cleaned = text.replace(Regex("\\[[^]]*]"), " ").replace(Regex("\\([^)]*\\)"), " ")
        .split(Regex("[.!?؟۔\\n]+")).lastOrNull().orEmpty()
    val tokens = Regex("[\\p{L}\\p{M}\\d]+(?:['’][\\p{L}\\p{M}]+)*").findAll(cleaned).map { it.value }.toList()
    val lastBarrier = tokens.indexOfLast { !isSuggestionLanguageText(it, Lang.AR) }
    return tokens.drop(lastBarrier + 1).filter { isSuggestionLanguageText(it, Lang.AR) }
        .map { it.lowercase(Locale.ROOT) }.takeLast(24)
}

private fun startsWithSuggestionPrefix(candidate: String, prefix: String, language: Lang): Boolean {
    if (prefix.isEmpty()) return true
    return normalizeSuggestionText(candidate, language).startsWith(normalizeSuggestionText(prefix, language))
}

internal fun normalizeSuggestionText(text: String, language: Lang): String {
    if (language == Lang.AR) return normalizeArabicSuggestionPrefix(text)
    if (language == Lang.TR) return text.lowercase(language.locale)
    if (language == Lang.KO) return normalizeKoreanSuggestionText(text)
    if (language == Lang.JA) return Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT)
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

internal fun normalizeArabicSuggestionPrefix(text: String): String {
    // Hot path while building the engine (called for every pool word, several times):
    // no per-character set allocation or boxing.
    val lowered = text.lowercase(Locale.ROOT)
    val out = StringBuilder(lowered.length)
    for (char in lowered) {
        when {
            char == 'ـ' -> Unit
            isArabicCombiningMark(char) -> Unit
            char == 'أ' || char == 'إ' || char == 'آ' || char == 'ٱ' -> out.append('ا')
            char == 'ى' -> out.append('ي')
            else -> out.append(char)
        }
    }
    return out.toString()
}

private fun isArabicCombiningMark(char: Char): Boolean {
    if (char.code < 0x0300) return false
    val type = Character.getType(char.code)
    return type == Character.NON_SPACING_MARK.toInt() ||
        type == Character.COMBINING_SPACING_MARK.toInt() ||
        type == Character.ENCLOSING_MARK.toInt()
}

/** True only when every letter in a candidate belongs to the selected language's script. */
internal fun isSuggestionLanguageText(text: String, language: Lang): Boolean {
    if (language == Lang.JA) return JapaneseScriptPolicy.isJapaneseWord(text)
    if (language == Lang.ZH) {
        var offset = 0
        if (text.isEmpty()) return false
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            if (!isHanCodePoint(codePoint)) return false
            offset += Character.charCount(codePoint)
        }
        return true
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
    if (language == Lang.ZH) {
        val word = text.trim()
        return word.codePointCount(0, word.length) in 1..40 && isSuggestionLanguageText(word, language)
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
