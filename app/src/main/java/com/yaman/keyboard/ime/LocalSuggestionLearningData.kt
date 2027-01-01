package com.yaman.keyboard.ime


/** Bounded learning recorder backed by the existing preference/sync maps. */
internal class LocalSuggestionLearningData(
    private val language: Lang,
    val words: LinkedHashMap<String, Int> = linkedMapOf(),
    val nextWords: LinkedHashMap<String, LinkedHashMap<String, Int>> = linkedMapOf(),
    val recentNextWords: LinkedHashMap<String, MutableList<String>> = linkedMapOf(),
    private val maxWords: Int = DEFAULT_MAX_WORDS,
    private val maxTransitions: Int = DEFAULT_MAX_TRANSITIONS,
    private val maxContextWords: Int = DEFAULT_MAX_CONTEXT_WORDS,
    private val recentLimit: Int = DEFAULT_RECENT_LIMIT,
    private val wordExclusionPolicy: () -> ArabicWordExclusionPolicy = { ArabicWordExclusionPolicyProvider.current() },
) {
    val recentWords: List<String> get() = recentNextWords[GLOBAL_RECENT_WORDS_CONTEXT].orEmpty()

    // Indexes over the same maps above. They exist only so a keystroke never
    // scans up to 1,000 learned words (or re-normalizes every follower) to
    // answer one prefix or one identity lookup; the maps, their order, the
    // counts and every eviction choice stay exactly as before. Anything
    // that mutates the maps outside this class (loading stored data) must
    // call rebuildIndexes() afterwards.
    private val wordByIdentity = HashMap<String, String>()
    private val identityByWord = HashMap<String, String>()
    private val wordsByPrefix = HashMap<String, LinkedHashSet<String>>()
    private val wordSequence = HashMap<String, Long>()
    private var nextWordSequence = 0L
    private val followerByIdentity = HashMap<String, HashMap<String, String>>()
    private var transitionCount = 0

    init {
        rebuildIndexes()
    }

    /** Rebuild every index from the current maps, preserving map order. */
    fun rebuildIndexes() {
        wordByIdentity.clear()
        identityByWord.clear()
        wordsByPrefix.clear()
        wordSequence.clear()
        nextWordSequence = 0L
        words.keys.forEach { indexWord(it) }
        followerByIdentity.clear()
        transitionCount = 0
        nextWords.forEach { (context, followers) ->
            val byIdentity = HashMap<String, String>()
            followers.keys.forEach { word ->
                byIdentity[suggestionIdentityKey(word, language)] = word
                transitionCount++
            }
            if (byIdentity.isNotEmpty()) followerByIdentity[context] = byIdentity
        }
    }

    private fun indexWord(word: String) {
        val identity = suggestionIdentityKey(word, language)
        wordByIdentity[identity] = word
        identityByWord[word] = identity
        wordsByPrefix.getOrPut(identity.take(2)) { linkedSetOf() }.add(word)
        wordSequence[word] = nextWordSequence++
    }

    private fun unindexWord(word: String) {
        val identity = suggestionIdentityKey(word, language)
        if (wordByIdentity[identity] == word) wordByIdentity.remove(identity)
        identityByWord.remove(word)
        wordsByPrefix[identity.take(2)]?.let { bucket ->
            bucket.remove(word)
            if (bucket.isEmpty()) wordsByPrefix.remove(identity.take(2))
        }
        wordSequence.remove(word)
    }

    /**
     * Learned words whose identity starts with [prefix], newest first: the
     * exact sequence the old full scan of [words] produced, reached through
     * the two-letter bucket instead of visiting every learned word.
     */
    fun wordsForPrefix(prefix: String): List<String> {
        val identityPrefix = suggestionIdentityKey(prefix, language)
        if (identityPrefix.isEmpty()) return emptyList()
        val bucketWords = if (identityPrefix.length >= 2) {
            wordsByPrefix[identityPrefix.take(2)].orEmpty()
        } else {
            wordsByPrefix.entries
                .filter { it.key.startsWith(identityPrefix) }
                .flatMap { it.value }
        }
        if (bucketWords.isEmpty()) return emptyList()
        return bucketWords
            .filter { identityByWord[it]?.startsWith(identityPrefix) == true }
            .sortedByDescending { wordSequence[it] ?: Long.MIN_VALUE }
    }

    /** Record one committed word immediately, using the same maps the app already synchronizes. */
    fun remember(word: String, contextBefore: String): Boolean {
        val safeWord = LearningPrivacyPolicy.sanitizeForLearning(word).trim()
        val exclusionPolicy = wordExclusionPolicy()
        if (exclusionPolicy.isBlockedWord(safeWord) ||
            !isLearnableSuggestionWord(safeWord, language) || !isPlainLearningText(safeWord, language)
        ) return false
        val savedWord = safeWord.lowercase(language.locale)
        val identity = suggestionIdentityKey(savedWord, language)
        val existingKey = wordByIdentity[identity]
        val oldCount = existingKey?.let { key ->
            unindexWord(key)
            words.remove(key)
        } ?: 0
        if (existingKey == null && words.size >= maxWords) {
            val evicted = words.minByOrNull { it.value }?.key
            if (evicted != null) {
                words.remove(evicted)
                unindexWord(evicted)
                val evictedIdentity = suggestionIdentityKey(evicted, language)
                recentWordsMutable().removeAll { suggestionIdentityKey(it, language) == evictedIdentity }
            }
        }
        words[savedWord] = (oldCount + 1).coerceAtMost(1000)
        indexWord(savedWord)

        val rawContext = LearningPrivacyPolicy.sanitizeForLearning(contextBefore)
        // A blocked, mixed-script, symbol or digit token is a barrier: no
        // pair is ever learned across it, so stripping such a token must not
        // silently re-attribute this word to an earlier word. Only the clean
        // words after the last barrier form the context.
        val rawTokens = rawContext.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun isBarrier(token: String): Boolean {
            val cleaned = token.trim { it in "\"«»()[]{}<>،؛:؛,.!?؟۔" }
            return cleaned.isNotEmpty() && (exclusionPolicy.isBlockedWord(cleaned) ||
                !isPlainLearningText(cleaned, language) ||
                !isLearnableSuggestionWord(cleaned, language))
        }
        val lastBarrier = rawTokens.indexOfLast(::isBarrier)
        val cleanContext = rawTokens.drop(lastBarrier + 1).joinToString(" ")
        val sentenceWords = suggestionContextWords(cleanContext, language, maxContextWords)
        val atSentenceStart = lastBarrier < 0
        // Reserved contexts use the existing transition fields, keeping the sync schema intact.
        val touchedContexts = LinkedHashSet<String>()
        fun record(context: String) {
            touchedContexts.add(context)
            recordTransition(context, savedWord)
        }
        record(GLOBAL_RECENT_WORDS_CONTEXT)
        if (sentenceWords.isEmpty() && atSentenceStart) {
            record(SENTENCE_START_CONTEXT_PREFIX)
        }
        for (size in 1..sentenceWords.size) {
            record(contextKey(sentenceWords.takeLast(size), language))
            if (atSentenceStart) {
                record(
                    SENTENCE_START_CONTEXT_PREFIX + contextKey(sentenceWords.take(size), language),
                )
            }
        }
        trimTransitions(touchedContexts)
        return true
    }

    /**
     * لغات بلا مسافات (الصينية واليابانية): يُحفظ ما اختير بعد نهاية النص نفسها،
     * بالأحرف لا بالكلمات، بالترتيب نفسه (الأحدث أولاً).
     */
    fun rememberChoice(word: String, contextBefore: String): Boolean {
        val safeWord = LearningPrivacyPolicy.sanitizeForLearning(word).trim()
        if (wordExclusionPolicy().isBlockedWord(safeWord) || !isLearnableSuggestionWord(safeWord, language)) return false
        val safeContext = LearningPrivacyPolicy.sanitizeForLearning(contextBefore)
        (choiceContextKeys(safeContext) + GLOBAL_CHOICES_CONTEXT).forEach { key ->
            val recent = recentNextWords.remove(key) ?: mutableListOf()
            promote(recent, safeWord, language, recentLimit)
            recentNextWords[key] = recent
        }
        val keys = recentNextWords.keys.filter { it.startsWith(CHOICE_CONTEXT_PREFIX) }
        keys.take((keys.size - MAX_CHOICE_CONTEXTS).coerceAtLeast(0)).forEach { recentNextWords.remove(it) }
        return true
    }

    /** Remove older excluded entries before they can influence local suggestions again. */
    fun pruneBlockedEntries(): Boolean {
        val exclusionPolicy = wordExclusionPolicy()
        var changed = false

        words.keys.toList().forEach { word ->
            if (exclusionPolicy.isBlockedWord(word)) {
                words.remove(word)
                changed = true
            }
        }

        nextWords.keys.toList().forEach { context ->
            if (exclusionPolicy.containsBlockedWord(context)) {
                nextWords.remove(context)
                changed = true
            }
        }
        nextWords.values.forEach { followers ->
            val before = followers.size
            followers.keys.removeAll(exclusionPolicy::isBlockedWord)
            if (followers.size != before) changed = true
        }
        nextWords.entries.removeAll { (_, followers) ->
            if (followers.isEmpty()) {
                changed = true
                true
            } else false
        }

        recentNextWords.keys.toList().forEach { context ->
            if (exclusionPolicy.containsBlockedWord(context)) {
                recentNextWords.remove(context)
                changed = true
            }
        }
        recentNextWords.values.forEach { recent ->
            val before = recent.size
            recent.removeAll(exclusionPolicy::isBlockedWord)
            if (recent.size != before) changed = true
        }
        recentNextWords.entries.removeAll { (_, recent) ->
            if (recent.isEmpty()) {
                changed = true
                true
            } else false
        }
        if (changed) rebuildIndexes()
        return changed
    }

    /**
     * The user deleted this word from suggestions: erase its whole learned
     * history (as a word, as a follower, and as context) so that if he later
     * writes it himself it is learned as a brand-new word, with fresh
     * recency and context from that moment, never restoring the old rank.
     */
    fun forget(word: String) {
        val identity = suggestionIdentityKey(word, language)
        if (identity.isBlank()) return
        words.keys.removeAll { suggestionIdentityKey(it, language) == identity }
        nextWords.keys.removeAll { context ->
            suggestionContextWords(context, language).any {
                suggestionIdentityKey(it, language) == identity
            }
        }
        nextWords.values.forEach { followers ->
            followers.keys.removeAll { suggestionIdentityKey(it, language) == identity }
        }
        nextWords.entries.removeAll { it.value.isEmpty() }
        recentNextWords.keys.removeAll { context ->
            suggestionContextWords(context, language).any {
                suggestionIdentityKey(it, language) == identity
            }
        }
        recentNextWords.values.forEach { followers ->
            followers.removeAll { suggestionIdentityKey(it, language) == identity }
        }
        recentNextWords.entries.removeAll { it.value.isEmpty() }
        rebuildIndexes()
    }

    fun clear() {
        words.clear()
        nextWords.clear()
        recentNextWords.clear()
        rebuildIndexes()
    }

    /**
     * The raw token immediately before this word, or null at a sentence
     * boundary. Surrounding punctuation is not part of the token; a token
     * containing symbols, digits or another script is returned as-is so the
     * caller can refuse to learn a pair across it.
     */
    private fun immediatePreviousWord(contextBefore: String): String? {
        val trimmed = contextBefore.trimEnd()
        if (trimmed.isEmpty() || trimmed.last() in ".!?؟۔\n") return null
        val token = trimmed.split(Regex("\\s+")).lastOrNull().orEmpty()
            .trim { it in "\"«»()[]{}<>،؛:؛" }
        return token.ifEmpty { null }
    }

    private fun recentWordsMutable(): MutableList<String> = recentNextWords.getOrPut(GLOBAL_RECENT_WORDS_CONTEXT) { mutableListOf() }

    private fun recordTransition(context: String, word: String) {
        val followers = nextWords.getOrPut(context) { linkedMapOf() }
        val identity = suggestionIdentityKey(word, language)
        val byIdentity = followerByIdentity.getOrPut(context) { HashMap() }
        val existingKey = byIdentity[identity]
        val oldCount = existingKey?.let(followers::remove) ?: 0
        if (existingKey == null) transitionCount++
        followers[word] = (oldCount + 1).coerceAtMost(1000)
        byIdentity[identity] = word
        promote(recentNextWords.getOrPut(context) { mutableListOf() }, word, language, recentLimit)
    }

    private fun removeTransition(context: String, word: String) {
        val followers = nextWords[context] ?: return
        if (followers.remove(word) != null) transitionCount--
        val byIdentity = followerByIdentity[context]
        val identity = suggestionIdentityKey(word, language)
        if (byIdentity?.get(identity) == word) byIdentity.remove(identity)
        if (byIdentity.isNullOrEmpty()) followerByIdentity.remove(context)
    }

    private fun trimTransitions(touchedContexts: Set<String>) {
        // Per-context cap: the recent list (what is actually shown) keeps the
        // latest seven; counts beyond a generous cap only bloat storage.
        // Only contexts this word touched can have grown past the cap, so
        // only they are checked; every other context was already trimmed.
        touchedContexts.forEach { context ->
            val followers = nextWords[context] ?: return@forEach
            while (followers.size > MAX_FOLLOWERS_PER_CONTEXT) {
                val weakest = followers.minByOrNull { it.value }?.key ?: break
                removeTransition(context, weakest)
            }
            if (followers.isEmpty()) nextWords.remove(context)
        }
        // Global cap: the maintained count replaces re-summing every context
        // and building a list of all transitions on every word. First prefer
        // evicting from contexts NOT touched by this keystroke so a context
        // the user just linked on Space is never immediately evicted.
        while (transitionCount > maxTransitions) {
            var weakestContext: String? = null
            var weakestWord: String? = null
            var weakestCount = Int.MAX_VALUE
            nextWords.forEach { (context, followers) ->
                if (context in touchedContexts) return@forEach
                followers.forEach { (word, count) ->
                    if (count < weakestCount) {
                        weakestCount = count
                        weakestContext = context
                        weakestWord = word
                    }
                }
            }
            if (weakestContext == null) {
                nextWords.forEach { (context, followers) ->
                    followers.forEach { (word, count) ->
                        if (count < weakestCount) {
                            weakestCount = count
                            weakestContext = context
                            weakestWord = word
                        }
                    }
                }
            }
            val context = weakestContext ?: return
            val word = weakestWord ?: return
            removeTransition(context, word)
            val wordIdentity = suggestionIdentityKey(word, language)
            recentNextWords[context]?.removeAll {
                suggestionIdentityKey(it, language) == wordIdentity
            }
            if (nextWords[context].isNullOrEmpty()) nextWords.remove(context)
            if (recentNextWords[context].isNullOrEmpty()) recentNextWords.remove(context)
        }
    }

    companion object {
        const val GLOBAL_RECENT_WORDS_CONTEXT = "~"
        const val SENTENCE_START_CONTEXT_PREFIX = "^ "
        const val CHOICE_CONTEXT_PREFIX = "> "
        const val GLOBAL_CHOICES_CONTEXT = "> *"
        const val MAX_CHOICE_CONTEXTS = 500
        const val DEFAULT_MAX_WORDS = 3000
        const val DEFAULT_MAX_TRANSITIONS = 25_000
        const val DEFAULT_MAX_CONTEXT_WORDS = 8
        const val DEFAULT_RECENT_LIMIT = 7
        const val MAX_FOLLOWERS_PER_CONTEXT = 80
        internal val WHITESPACE_REGEX = Regex("\\s+")
        internal val BRACKET_CONTENT_REGEX = Regex("\\[[^]]*]")
        internal val PAREN_CONTENT_REGEX = Regex("\\([^)]*\\)")
        internal val SENTENCE_SPLIT_REGEX = Regex("[.!?؟۔\\n]+")
    }
}

/** Words in only the active sentence; comma and semicolon deliberately preserve the context. */
internal fun suggestionContextWords(text: String, language: Lang, maxWords: Int = 24): List<String> {
    val currentSentence = text
        .replace(LocalSuggestionLearningData.BRACKET_CONTENT_REGEX, " ")
        .replace(LocalSuggestionLearningData.PAREN_CONTENT_REGEX, " ")
        .split(LocalSuggestionLearningData.SENTENCE_SPLIT_REGEX)
        .lastOrNull()
        .orEmpty()
    val tokens = languageWordRegex(language)
        .findAll(currentSentence)
        .map { it.value }
        .toList()
    val lastOtherLanguage = tokens.indexOfLast { !isSuggestionLanguageText(it, language) }
    return tokens.drop(lastOtherLanguage + 1)
        .filter { isSuggestionLanguageText(it, language) }
        .map { it.lowercase(language.locale) }
        .takeLast(maxWords.coerceAtLeast(0))
}

internal fun suggestionIdentityKey(text: String, language: Lang): String = normalizeSuggestionText(text, language)

internal fun contextKey(words: List<String>, language: Lang): String =
    words.joinToString(" ") { suggestionIdentityKey(it, language) }

/** مفاتيح سياق الصينية واليابانية: آخر 7 أحرف متصلة ثم أقل حتى حرف واحد. */
internal fun choiceContextKeys(textBefore: String): List<String> {
    val run = textBefore.takeLastWhile { it.isLetter() }
    val prefix = LocalSuggestionLearningData.CHOICE_CONTEXT_PREFIX
    if (run.isEmpty()) return listOf("$prefix^")
    return (minOf(MAX_SUGGESTION_CONTEXT_WORDS, run.length) downTo 1).map { prefix + run.takeLast(it) }
}

/** أطول سياق يُبحث به عن كلمات المستخدم. */
internal const val MAX_SUGGESTION_CONTEXT_WORDS = 7

/**
 * مفاتيح سياق الجملة الحالية من الأطول (7 كلمات) إلى الأقصر (كلمة واحدة)،
 * وفي أول الجملة مفتاح بداية الجملة.
 */
internal fun suggestionContextKeys(contextWords: List<String>, language: Lang): List<String> =
    if (contextWords.isEmpty()) {
        listOf(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)
    } else {
        (minOf(MAX_SUGGESTION_CONTEXT_WORDS, contextWords.size) downTo 1)
            .map { contextKey(contextWords.takeLast(it), language) }
    }

/**
 * كلمات المستخدم المحفوظة في السياقات الأخص من الكلمة السابقة وحدها
 * (أو في أول الجملة): الأطول سياقاً أولاً، وفي كل سياق الأحدث ثم الأكثر.
 */
internal fun longContextWords(
    contextWords: List<String>,
    language: Lang,
    counts: Map<String, Map<String, Int>>,
    recent: Map<String, List<String>>,
): List<String> {
    val keys = suggestionContextKeys(contextWords, language)
    return (if (contextWords.isEmpty()) keys else keys.dropLast(1)).flatMap { key ->
        recent[key].orEmpty() + counts[key]?.entries?.sortedByDescending { it.value }?.map { it.key }.orEmpty()
    }.distinctBy { suggestionIdentityKey(it, language) }
}

private fun promote(recent: MutableList<String>, word: String, language: Lang, limit: Int) {
    val key = suggestionIdentityKey(word, language)
    recent.removeAll { suggestionIdentityKey(it, language) == key }
    recent.add(0, word)
    while (recent.size > limit.coerceAtLeast(0)) recent.removeAt(recent.lastIndex)
}
