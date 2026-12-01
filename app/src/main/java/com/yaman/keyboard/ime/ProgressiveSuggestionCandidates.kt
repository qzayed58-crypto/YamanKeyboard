package com.yaman.keyboard.ime

/** Preserves still-matching candidates as an optional-language prefix grows. */
internal class ProgressiveSuggestionCandidates {
    private var previousLanguage: Lang? = null
    private var previousContext: String? = null
    private var previousPrefix = ""
    private var previousCandidates: List<String> = emptyList()

    fun apply(
        language: Lang,
        context: String,
        prefix: String,
        candidates: List<String>,
        maxSuggestions: Int,
        matchesPrefix: (candidate: String, prefix: String) -> Boolean,
        rank: (candidate: String, prefix: String) -> Int = { _, _ -> 0 },
    ): List<String> {
        if (!LanguagePackActivationPolicy.isOptionalLanguage(language)) {
            reset()
            return candidates.take(maxSuggestions.coerceAtLeast(0))
        }

        if (prefix.isEmpty()) {
            previousLanguage = language
            previousContext = context
            previousPrefix = ""
            previousCandidates = candidates
            return candidates.take(maxSuggestions.coerceAtLeast(0))
        }

        val normalizedPrefix = normalizeSuggestionText(prefix, language)
        val continuesPreviousInput = previousLanguage == language &&
            previousContext == context &&
            normalizedPrefix.startsWith(previousPrefix)
        val retained = if (continuesPreviousInput) {
            previousCandidates.filter { matchesPrefix(it, prefix) }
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
        return result
    }

    fun reset() {
        previousLanguage = null
        previousContext = null
        previousPrefix = ""
        previousCandidates = emptyList()
    }
}
