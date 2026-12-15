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

    /** Record one committed word immediately, using the same maps the app already synchronizes. */
    fun remember(word: String, contextBefore: String): Boolean {
        val safeWord = LearningPrivacyPolicy.sanitizeForLearning(word).trim()
        val exclusionPolicy = wordExclusionPolicy()
        if (exclusionPolicy.isBlockedWord(safeWord) ||
            !isLearnableSuggestionWord(safeWord, language) || !isPlainLearningText(safeWord, language)
        ) return false
        val savedWord = safeWord.lowercase(language.locale)
        val identity = suggestionIdentityKey(savedWord, language)
        val existingKey = words.keys.firstOrNull { suggestionIdentityKey(it, language) == identity }
        val oldCount = existingKey?.let(words::remove) ?: 0
        if (existingKey == null && words.size >= maxWords) {
            val evicted = words.minByOrNull { it.value }?.key
            if (evicted != null) {
                words.remove(evicted)
                recentWordsMutable().removeAll { suggestionIdentityKey(it, language) == suggestionIdentityKey(evicted, language) }
            }
        }
        words[savedWord] = (oldCount + 1).coerceAtMost(1000)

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
        recordTransition(GLOBAL_RECENT_WORDS_CONTEXT, savedWord)
        if (sentenceWords.isEmpty() && atSentenceStart) {
            recordTransition(SENTENCE_START_CONTEXT_PREFIX, savedWord)
        }
        for (size in 1..sentenceWords.size) {
            recordTransition(contextKey(sentenceWords.takeLast(size), language), savedWord)
            if (atSentenceStart) {
                recordTransition(
                    SENTENCE_START_CONTEXT_PREFIX + contextKey(sentenceWords.take(size), language),
                    savedWord,
                )
            }
        }
        trimTransitions()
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
    }

    fun clear() {
        words.clear()
        nextWords.clear()
        recentNextWords.clear()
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
        val existingKey = followers.keys.firstOrNull { suggestionIdentityKey(it, language) == identity }
        val oldCount = existingKey?.let(followers::remove) ?: 0
        followers[word] = (oldCount + 1).coerceAtMost(1000)
        promote(recentNextWords.getOrPut(context) { mutableListOf() }, word, language, recentLimit)
    }

    private fun trimTransitions() {
        // Per-context cap: the recent list (what is actually shown) keeps the
        // latest seven; counts beyond a generous cap only bloat storage.
        nextWords.values.forEach { followers ->
            while (followers.size > MAX_FOLLOWERS_PER_CONTEXT) {
                val weakest = followers.minByOrNull { it.value }?.key ?: break
                followers.remove(weakest)
            }
        }
        fun total(): Int = nextWords.values.sumOf { it.size }
        while (total() > maxTransitions) {
            data class Weakest(val context: String, val word: String, val count: Int)
            val weakest = buildList {
                nextWords.forEach { (context, followers) ->
                    followers.forEach { (word, count) -> add(Weakest(context, word, count)) }
                }
            }.minByOrNull { it.count } ?: return
            nextWords[weakest.context]?.remove(weakest.word)
            recentNextWords[weakest.context]?.removeAll {
                suggestionIdentityKey(it, language) == suggestionIdentityKey(weakest.word, language)
            }
            if (nextWords[weakest.context].isNullOrEmpty()) nextWords.remove(weakest.context)
            if (recentNextWords[weakest.context].isNullOrEmpty()) recentNextWords.remove(weakest.context)
        }
    }

    companion object {
        const val GLOBAL_RECENT_WORDS_CONTEXT = "~"
        const val SENTENCE_START_CONTEXT_PREFIX = "^ "
        const val DEFAULT_MAX_WORDS = 1000
        const val DEFAULT_MAX_TRANSITIONS = 10_000
        const val DEFAULT_MAX_CONTEXT_WORDS = 8
        const val DEFAULT_RECENT_LIMIT = 7
        const val MAX_FOLLOWERS_PER_CONTEXT = 50
    }
}

/** Words in only the active sentence; comma and semicolon deliberately preserve the context. */
internal fun suggestionContextWords(text: String, language: Lang, maxWords: Int = 24): List<String> {
    val currentSentence = text
        .replace(Regex("\\[[^]]*]"), " ")
        .replace(Regex("\\([^)]*\\)"), " ")
        .split(Regex("[.!?؟۔\\n]+"))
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

private fun promote(recent: MutableList<String>, word: String, language: Lang, limit: Int) {
    val key = suggestionIdentityKey(word, language)
    recent.removeAll { suggestionIdentityKey(it, language) == key }
    recent.add(0, word)
    while (recent.size > limit.coerceAtLeast(0)) recent.removeAt(recent.lastIndex)
}
