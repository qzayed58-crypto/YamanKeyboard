package com.yaman.keyboard.ime

import android.content.Context

/** Local-only complete-token exclusion used at learning and suggestion boundaries. */
internal class ArabicWordExclusionPolicy private constructor(
    private val blockedWordKeys: Set<String>,
    private val blockedFragments: Set<String>,
) {
    fun isBlockedWord(word: String): Boolean = normalize(word).let { normalized ->
        normalized.isNotEmpty() &&
            (normalized in blockedWordKeys || blockedFragments.any { fragment -> normalized.contains(fragment) })
    }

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
        const val FRAGMENTS_ASSET_NAME = "arabic_word_exclusion_fragments.txt"
        private val wordTokens = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")

        fun fromEntries(
            entries: Iterable<String>,
            fragments: Iterable<String> = emptyList(),
        ): ArabicWordExclusionPolicy {
            val keys = linkedSetOf<String>()
            entries.forEach { entry ->
                val word = entry.filterNot { it.isWhitespace() }
                if (word.isBlank()) return@forEach
                val normalized = normalize(word)
                keys += normalized
                if (normalized.endsWith('ة')) keys += normalized.dropLast(1) + 'ه'
            }
            val fragmentKeys = linkedSetOf<String>()
            fragments.forEach { fragment ->
                val value = fragment.trim()
                if (value.isBlank() || value.any { it.isWhitespace() }) return@forEach
                val normalized = normalize(value)
                if (normalized.isBlank()) return@forEach
                fragmentKeys += normalized
                if (normalized.endsWith('ة')) fragmentKeys += normalized.dropLast(1) + 'ه'
            }
            return ArabicWordExclusionPolicy(keys, fragmentKeys)
        }

        fun fromAsset(context: Context): ArabicWordExclusionPolicy {
            val entries = context.assets.open(ASSET_NAME).bufferedReader().useLines { it.toList() }
            val fragments = context.assets.open(FRAGMENTS_ASSET_NAME).bufferedReader().useLines { it.toList() }
            return fromEntries(entries, fragments)
        }

        fun empty(): ArabicWordExclusionPolicy = fromEntries(emptyList())

        private fun normalize(word: String): String = normalizeArabicSuggestionPrefix(word)
    }
}

/** Loaded once before input learning starts; the word data never leaves this process. */
internal object ArabicWordExclusionPolicyProvider {
    @Volatile private var policy: ArabicWordExclusionPolicy = ArabicWordExclusionPolicy.empty()
    @Volatile private var loaded = false
    private val lock = Any()

    fun load(context: Context) {
        synchronized(lock) {
            policy = ArabicWordExclusionPolicy.fromAsset(context)
            loaded = true
        }
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        load(context)
    }

    internal fun setForTests(value: ArabicWordExclusionPolicy) = synchronized(lock) {
        policy = value
        loaded = true
    }

    fun current(): ArabicWordExclusionPolicy = policy
}
