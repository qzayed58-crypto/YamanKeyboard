package com.yaman.keyboard.ime

import android.content.Context
import java.text.BreakIterator
import java.util.Locale

/** Local-only complete-token exclusion used at learning and suggestion boundaries. */
internal class ArabicWordExclusionPolicy private constructor(
    private val blockedWordKeys: Set<String>,
) {
    data class CompletedWordMask(val original: String, val replacement: String)

    fun isBlockedWord(word: String): Boolean = normalize(word).let { normalized ->
        normalized.isNotEmpty() && normalized in blockedWordKeys
    }

    fun containsBlockedWord(text: String): Boolean =
        wordTokens.findAll(text).any { isBlockedWord(it.value) }

    /** Remove excluded complete tokens from stored or suggestion context, preserving boundaries. */
    fun removeBlockedWords(text: String): String = wordTokens.replace(text) { match ->
        if (isBlockedWord(match.value)) " " else match.value
    }

    fun filterSuggestions(candidates: List<String>): List<String> =
        candidates.filterNot(::containsBlockedWord)

    /** Return a middle-letter mask only for an exact token finalized by the SPACE key. */
    fun maskCompletedWordAfterSpace(textBeforeCursor: String, spacePressed: Boolean): CompletedWordMask? {
        if (!spacePressed) return null
        val match = wordTokens.findAll(textBeforeCursor).lastOrNull() ?: return null
        if (match.range.last != textBeforeCursor.lastIndex || !isBlockedWord(match.value)) return null
        return CompletedWordMask(match.value, maskMiddleLetters(match.value))
    }

    private fun maskMiddleLetters(word: String): String {
        val clusters = graphemeClusters(word)
        val letterIndices = clusters.indices.filter { index -> clusters[index].any { Character.isLetter(it) } }
        if (letterIndices.isEmpty()) return word
        val countToMask = when {
            letterIndices.size == 3 -> 1
            letterIndices.size > 3 -> 2
            else -> letterIndices.size
        }
        val firstToMask = (letterIndices.size - countToMask) / 2
        val hiddenIndices = letterIndices.subList(firstToMask, firstToMask + countToMask).toSet()
        return clusters.mapIndexed { index, cluster -> if (index in hiddenIndices) "*" else cluster }.joinToString("")
    }

    private fun graphemeClusters(text: String): List<String> {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        val clusters = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            clusters += text.substring(start, end)
            start = end
            end = iterator.next()
        }
        return clusters
    }

    companion object {
        const val ASSET_NAME = "arabic_word_exclusion.txt"
        private val wordTokens = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")

        fun fromEntries(entries: Iterable<String>): ArabicWordExclusionPolicy {
            val keys = linkedSetOf<String>()
            entries.forEach { entry ->
                val word = entry.trim()
                if (word.isEmpty() || word.any { it.isWhitespace() }) return@forEach
                val normalized = normalize(word)
                if (normalized.isNotEmpty()) keys += normalized
            }
            return ArabicWordExclusionPolicy(keys)
        }

        fun fromAsset(context: Context): ArabicWordExclusionPolicy {
            val entries = context.assets.open(ASSET_NAME).bufferedReader().useLines { it.toList() }
            return fromEntries(entries)
        }

        fun empty(): ArabicWordExclusionPolicy = fromEntries(emptyList())

        /** Ignore Arabic combining marks only; preserve spelling, letters, and token boundaries. */
        private fun normalize(word: String): String = buildString(word.length) {
            word.forEach { char -> if (!isArabicDiacritic(char)) append(char) }
        }

        private fun isArabicDiacritic(char: Char): Boolean = when (char.code) {
            in 0x0610..0x061A,
            in 0x064B..0x065F,
            0x0670,
            in 0x06D6..0x06ED -> true
            else -> false
        }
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
