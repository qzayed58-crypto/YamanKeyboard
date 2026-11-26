package com.yaman.keyboard.ime

import java.util.Locale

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
        val savedWord = safeWord.lowercase(Locale.ROOT)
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

        val safeContext = exclusionPolicy.removeBlockedWords(LearningPrivacyPolicy.sanitizeForLearning(contextBefore))
        val sentenceWords = suggestionContextWords(safeContext, language, maxContextWords)
        // Reserved contexts use the existing transition fields, keeping the sync schema intact.
        recordTransition(GLOBAL_RECENT_WORDS_CONTEXT, savedWord)
        if (sentenceWords.isEmpty()) recordTransition(SENTENCE_START_CONTEXT_PREFIX, savedWord)

        for (size in 1..sentenceWords.size) {
            val trailingContext = contextKey(sentenceWords.takeLast(size), language)
            recordTransition(trailingContext, savedWord)
            val sentenceStartContext = SENTENCE_START_CONTEXT_PREFIX + contextKey(sentenceWords.take(size), language)
            recordTransition(sentenceStartContext, savedWord)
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

    fun clear() {
        words.clear()
        nextWords.clear()
        recentNextWords.clear()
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
    val tokens = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        .findAll(currentSentence)
        .map { it.value }
        .toList()
    val lastOtherLanguage = tokens.indexOfLast { !isSuggestionLanguageText(it, language) }
    return tokens.drop(lastOtherLanguage + 1)
        .filter { isSuggestionLanguageText(it, language) }
        .map { it.lowercase(Locale.ROOT) }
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
