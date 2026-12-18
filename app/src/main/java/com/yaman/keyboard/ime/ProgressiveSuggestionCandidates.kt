package com.yaman.keyboard.ime

/** Preserves still-matching candidates as an optional-language prefix grows. */
internal class ProgressiveSuggestionCandidates {
    private var previousLanguage: Lang? = null
    private var previousContext: String? = null
    private var previousPrefix = ""
    private var previousCandidates: List<String> = emptyList()
    private var previousReuseKey: Any? = null
    private var japaneseHistoryContext: String? = null
    private val japaneseCandidatesByPrefix = linkedMapOf<String, List<String>>()

    fun apply(
        language: Lang,
        context: String,
        prefix: String,
        candidates: List<String>,
        maxSuggestions: Int,
        matchesPrefix: (candidate: String, prefix: String) -> Boolean,
        rank: (candidate: String, prefix: String) -> Int = { _, _ -> 0 },
        reuseKey: Any? = null,
    ): List<String> {
        if (!LanguagePackActivationPolicy.isOptionalLanguage(language) && language != Lang.AR) {
            reset()
            return candidates.take(maxSuggestions.coerceAtLeast(0))
        }

        if (language == Lang.JA) {
            if (japaneseHistoryContext != context) {
                japaneseCandidatesByPrefix.clear()
                japaneseHistoryContext = context
            }
        } else {
            clearJapaneseHistory()
        }

        if (language == Lang.ZH) {
            return applyChinese(prefix, context, candidates, maxSuggestions, matchesPrefix)
        }

        if (prefix.isEmpty()) {
            previousLanguage = language
            previousContext = context
            previousPrefix = ""
            previousCandidates = candidates
            previousReuseKey = reuseKey
            if (language == Lang.JA) rememberJapaneseCandidates("", candidates)
            return candidates.take(maxSuggestions.coerceAtLeast(0))
        }

        val normalizedPrefix = normalizeSuggestionText(prefix, language)
        val sameInputContext = previousLanguage == language && previousContext == context
        val continuesPreviousInput = previousLanguage == language &&
            previousContext == context &&
            normalizedPrefix.startsWith(previousPrefix)
        val backsUpJapaneseInput = language == Lang.JA && sameInputContext && normalizedPrefix.isNotEmpty() &&
            previousPrefix.startsWith(normalizedPrefix)
        val canReuseJapaneseCandidates = language == Lang.JA && sameInputContext &&
            (continuesPreviousInput || backsUpJapaneseInput || normalizedPrefix == previousPrefix)
        val historicalCandidates = if (canReuseJapaneseCandidates) {
            japaneseCandidatesByPrefix[normalizedPrefix].orEmpty()
        } else emptyList()
        val retained = if (continuesPreviousInput || backsUpJapaneseInput || canReuseJapaneseCandidates) {
            (historicalCandidates + previousCandidates).filter { matchesPrefix(it, prefix) }
        } else emptyList()
        val ordered = linkedMapOf<String, String>()
        (retained + candidates).forEach { candidate ->
            ordered.putIfAbsent(suggestionIdentityKey(candidate, language), candidate)
        }
        val result = ordered.values.sortedBy { rank(it, prefix) }.take(maxSuggestions.coerceAtLeast(0))

        previousLanguage = language
        previousContext = context
        previousPrefix = normalizedPrefix
        previousCandidates = result
        previousReuseKey = reuseKey
        if (language == Lang.JA) rememberJapaneseCandidates(normalizedPrefix, result)
        return result
    }

    /**
     * Returns previously ranked Arabic candidates that still match a longer prefix.
     * The caller can skip a full lookup when these candidates already fill the row,
     * or search only for the missing slots while suppressing these retained entries.
     */
    fun reusablePrefixCandidates(
        language: Lang,
        context: String,
        prefix: String,
        maxSuggestions: Int,
        matchesPrefix: (candidate: String, prefix: String) -> Boolean,
        reuseKey: Any? = null,
    ): List<String>? {
        if (language != Lang.AR || prefix.isEmpty()) return null
        val normalizedPrefix = normalizeSuggestionText(prefix, language)
        if (previousLanguage != language || previousContext != context ||
            previousReuseKey != reuseKey ||
            normalizedPrefix.length <= previousPrefix.length ||
            !normalizedPrefix.startsWith(previousPrefix)
        ) return null

        val ordered = linkedMapOf<String, String>()
        previousCandidates.asSequence()
            .filter { matchesPrefix(it, prefix) }
            .forEach { ordered.putIfAbsent(suggestionIdentityKey(it, language), it) }
        return ordered.values.take(maxSuggestions.coerceIn(0, 7))
    }

    private fun rememberJapaneseCandidates(prefix: String, candidates: List<String>) {
        val ordered = linkedMapOf<String, String>()
        (japaneseCandidatesByPrefix[prefix].orEmpty() + candidates).forEach { candidate ->
            ordered.putIfAbsent(suggestionIdentityKey(candidate, Lang.JA), candidate)
        }
        japaneseCandidatesByPrefix[prefix] = ordered.values.take(MAX_JAPANESE_CANDIDATE_HISTORY)
        while (japaneseCandidatesByPrefix.size > MAX_JAPANESE_PREFIX_HISTORY) {
            japaneseCandidatesByPrefix.entries.firstOrNull()?.key?.let(japaneseCandidatesByPrefix::remove) ?: break
        }
    }

    private fun clearJapaneseHistory() {
        japaneseHistoryContext = null
        japaneseCandidatesByPrefix.clear()
    }

    /** Chinese slots are stable: center, physical right, physical left, then the top row. */
    private fun applyChinese(
        prefix: String,
        context: String,
        candidates: List<String>,
        maxSuggestions: Int,
        matchesPrefix: (candidate: String, prefix: String) -> Boolean,
    ): List<String> {
        val limit = maxSuggestions.coerceIn(0, 7)
        val normalizedPrefix = normalizeSuggestionText(prefix, Lang.ZH)
        if (prefix.isEmpty() || limit == 0) {
            previousLanguage = Lang.ZH
            previousContext = context
            previousPrefix = normalizedPrefix
            previousCandidates = emptyList()
            return emptyList()
        }

        val continuesPreviousInput = previousLanguage == Lang.ZH &&
            previousContext == context && previousPrefix.isNotEmpty() &&
            normalizedPrefix.startsWith(previousPrefix)
        val slots = arrayOfNulls<String>(limit)
        if (continuesPreviousInput) {
            previousCandidates.take(limit).forEachIndexed { slot, candidate ->
                if (candidate.isNotBlank() && matchesPrefix(candidate, prefix)) slots[slot] = candidate
            }
        }

        val used = slots.filterNotNull().mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        for (candidate in candidates) {
            if (slots.all { it != null }) break
            if (!isLearnableSuggestionWord(candidate, Lang.ZH) ||
                SharedSuggestionPolicy.containsBlockedWord(candidate) || !matchesPrefix(candidate, prefix)
            ) continue
            val key = suggestionIdentityKey(candidate, Lang.ZH)
            if (key in used) continue
            val slot = slots.indexOfFirst { it == null }
            if (slot < 0) break
            slots[slot] = candidate
            used += key
        }

        val result = if (slots.any { it != null }) slots.map { it.orEmpty() } else emptyList()
        previousLanguage = Lang.ZH
        previousContext = context
        previousPrefix = normalizedPrefix
        previousCandidates = result
        return result
    }

    fun reset() {
        previousLanguage = null
        previousContext = null
        previousPrefix = ""
        previousCandidates = emptyList()
        previousReuseKey = null
        clearJapaneseHistory()
    }

    private companion object {
        const val MAX_JAPANESE_CANDIDATE_HISTORY = 32
        const val MAX_JAPANESE_PREFIX_HISTORY = 64
    }
}
