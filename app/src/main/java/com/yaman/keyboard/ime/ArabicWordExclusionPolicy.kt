package com.yaman.keyboard.ime

import android.content.Context

/** Local-only exact-word exclusion used at learning and suggestion boundaries. */
internal class ArabicWordExclusionPolicy private constructor(
    private val blockedWordKeys: Set<String>,
) {
    fun isBlockedWord(word: String): Boolean = normalize(word).let { it.isNotEmpty() && it in blockedWordKeys }

    fun containsBlockedWord(text: String): Boolean =
        wordTokens.findAll(text).any { isBlockedWord(it.value) }

    /** Remove blocked complete tokens from context while preserving punctuation and word boundaries. */
    fun removeBlockedWords(text: String): String = wordTokens.replace(text) { match ->
        if (isBlockedWord(match.value)) " " else match.value
    }

    fun filterSuggestions(candidates: List<String>): List<String> =
        candidates.filterNot(::containsBlockedWord)

    companion object {
        const val ASSET_NAME = "arabic_word_exclusion.txt"
        private val wordTokens = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")

        fun fromEntries(entries: Iterable<String>): ArabicWordExclusionPolicy {
            val keys = linkedSetOf<String>()
            entries.forEach { entry ->
                val word = entry.filterNot { it.isWhitespace() }
                if (word.isBlank()) return@forEach
                val normalized = normalize(word)
                keys += normalized
                if (normalized.endsWith('ة')) keys += normalized.dropLast(1) + 'ه'
            }
            return ArabicWordExclusionPolicy(keys)
        }

        fun fromAsset(context: Context): ArabicWordExclusionPolicy =
            context.assets.open(ASSET_NAME).bufferedReader().useLines { lines -> fromEntries(lines.toList()) }

        fun empty(): ArabicWordExclusionPolicy = fromEntries(emptyList())

        private fun normalize(word: String): String = normalizeArabicSuggestionPrefix(word)
    }
}

/** Loaded once before input learning starts; the word data never leaves this process. */
internal object ArabicWordExclusionPolicyProvider {
    @Volatile private var policy: ArabicWordExclusionPolicy = ArabicWordExclusionPolicy.empty()

    fun load(context: Context) {
        policy = ArabicWordExclusionPolicy.fromAsset(context)
    }

    fun current(): ArabicWordExclusionPolicy = policy
}
