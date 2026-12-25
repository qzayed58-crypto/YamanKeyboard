package com.yaman.keyboard.ime

import android.content.Context
import java.text.BreakIterator
import java.util.Locale

/** Local-only complete-token exclusion used at learning and suggestion boundaries. */
internal class ArabicWordExclusionPolicy private constructor(
    private val blockedWordKeys: Set<String>,
    private val requestedMaskKeys: Set<String>,
    private val zaghbRootEnabled: Boolean,
) {
    data class CompletedWordMask(val original: String, val replacement: String)

    private val isEmpty: Boolean =
        blockedWordKeys.isEmpty() && requestedMaskKeys.isEmpty() && !zaghbRootEnabled

    fun isBlockedWord(word: String): Boolean {
        if (isEmpty || word.isEmpty()) return false
        val normalized = normalize(word)
        if (normalized.isEmpty()) return false
        if (normalized in blockedWordKeys) return true
        if (zaghbRootEnabled && isZaghbRelated(normalized)) return true
        if (word.contains('*') && isBlockedMask(normalized)) return true
        val foldedAlef = foldAlefVariants(normalized)
        if (foldedAlef !== normalized && foldedAlef == AJLAKH_KEY && AJLAKH_KEY in blockedWordKeys) return true
        if (foldedAlef.contains('ة') || foldedAlef !== normalized) {
            val foldedContent = foldedAlef.replace('ة', 'ه')
            if (foldedContent == EXPLICIT_CONTENT_KEY && EXPLICIT_CONTENT_KEY in blockedWordKeys) return true
        }
        return false
    }

    fun containsBlockedWord(text: String): Boolean {
        if (isEmpty || text.isEmpty()) return false
        if (wordTokens.findAll(text).any { isBlockedWord(it.value) }) return true
        return text.contains('*') && maskedWordTokens.findAll(text).any { isBlockedMask(it.value) }
    }

    /** Remove excluded complete tokens and their requested masked forms from stored contexts. */
    fun removeBlockedWords(text: String): String {
        if (isEmpty || text.isEmpty()) return text
        val withoutBlockedWords = wordTokens.replace(text) { match ->
            if (isBlockedWord(match.value)) " " else match.value
        }
        if (!withoutBlockedWords.contains('*')) return withoutBlockedWords
        return maskedWordTokens.replace(withoutBlockedWords) { match ->
            if (isBlockedMask(match.value)) " " else match.value
        }
    }

    fun filterSuggestions(candidates: List<String>): List<String> =
        if (isEmpty || candidates.isEmpty()) candidates else candidates.filterNot(::containsBlockedWord)

    /** Return the requested mask only for an exact token finalized by the SPACE key. */
    fun maskCompletedWordAfterSpace(textBeforeCursor: String, spacePressed: Boolean): CompletedWordMask? {
        if (!spacePressed || isEmpty || textBeforeCursor.isEmpty()) return null
        if (textBeforeCursor.last().isWhitespace()) return null
        val match = wordTokens.findAll(textBeforeCursor).lastOrNull() ?: return null
        if (match.range.last != textBeforeCursor.lastIndex || !isBlockedWord(match.value)) return null
        return CompletedWordMask(match.value, maskRequestedWord(match.value, zaghbRootEnabled))
    }

    private fun isBlockedMask(word: String): Boolean {
        if (!word.contains('*')) return false
        val normalized = normalizeMask(word)
        if (normalized in requestedMaskKeys) return true
        if (!zaghbRootEnabled || !normalized.endsWith("**") || normalized.dropLast(2).contains('*')) return false
        val visiblePrefix = normalized.dropLast(2)
        val rootOffset = visiblePrefix.lastIndexOf("زغ")
        if (rootOffset < 0) return false
        val visibleRoot = visiblePrefix.substring(rootOffset)
        return visibleRoot == "زغ" || visibleRoot.startsWith("زغب")
    }

    private fun maskRequestedWord(word: String, rootEnabled: Boolean): String {
        val normalized = normalizeBlockedWord(word)
        return when {
            normalized == EXPLICIT_CONTENT_KEY -> maskMiddleLetters(word, exactCount = 3)
            normalized in requestedLastTwoMaskKeys || (rootEnabled && isZaghbRelated(normalized)) ->
                maskLastLetters(word, count = 2)
            else -> maskMiddleLetters(word)
        }
    }

    companion object {
        const val ASSET_NAME = "arabic_word_exclusion.txt"
        private const val EXPLICIT_CONTENT_KEY = "اباحيه"
        private const val AJLAKH_KEY = "اجلخ"
        private val wordTokens = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")
        private val maskedWordTokens = Regex("(?<![\\p{L}\\p{M}])[\\p{L}\\p{M}]*\\*+[\\p{L}\\p{M}]*(?![\\p{L}\\p{M}])")
        private val arabicAlefVariants = listOf('ا', 'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ', 'ٵ')
        private val explicitContentSpellings = arabicAlefVariants.flatMap { alef ->
            listOf("${alef}باحية", "${alef}باحيه")
        }
        private val requestedLastTwoMaskWords = setOf(
            "نيك", "نيكني", "سكس", "أجلخ", "اجلخ",
            "زغب", "أزغب", "ازغب", "مزغوب", "مزغوبة",
        )
        private val requestedLastTwoMaskKeys = requestedLastTwoMaskWords.map(::normalizeBlockedWord).toSet()

        private fun maskMiddleLetters(word: String, exactCount: Int? = null): String {
            val clusters = graphemeClusters(word)
            val letterIndices = clusters.indices.filter { index -> clusters[index].any { Character.isLetter(it) } }
            if (letterIndices.isEmpty()) return word
            val countToMask = exactCount?.coerceAtMost(letterIndices.size) ?: when {
                letterIndices.size == 3 -> 1
                letterIndices.size > 3 -> 2
                else -> letterIndices.size
            }
            val firstToMask = (letterIndices.size - countToMask) / 2
            val hiddenIndices = letterIndices.subList(firstToMask, firstToMask + countToMask).toSet()
            return clusters.mapIndexed { index, cluster -> if (index in hiddenIndices) "*" else cluster }.joinToString("")
        }

        private fun maskLastLetters(word: String, count: Int): String {
            val clusters = graphemeClusters(word)
            val letterIndices = clusters.indices.filter { index -> clusters[index].any { Character.isLetter(it) } }
            if (letterIndices.isEmpty()) return word
            val hiddenIndices = letterIndices.takeLast(count.coerceAtMost(letterIndices.size)).toSet()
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

        fun fromEntries(entries: Iterable<String>): ArabicWordExclusionPolicy {
            val keys = linkedSetOf<String>()
            val maskKeys = linkedSetOf<String>()
            var zaghbRootEnabled = false
            entries.forEach { entry ->
                val word = entry.trim()
                if (word.isEmpty() || word.any { it.isWhitespace() }) return@forEach
                val normalized = normalizeBlockedWord(word)
                if (normalized.isEmpty()) return@forEach
                keys += normalized
                if (isZaghbRelated(normalize(word))) zaghbRootEnabled = true
                when {
                    normalized == EXPLICIT_CONTENT_KEY ->
                        explicitContentSpellings.forEach { spelling ->
                            maskKeys += normalizeMask(maskMiddleLetters(spelling, exactCount = 3))
                        }
                    normalized in requestedLastTwoMaskKeys || isZaghbRelated(normalize(word)) ->
                        maskKeys += normalizeMask(maskLastLetters(word, count = 2))
                }
            }
            if (zaghbRootEnabled) {
                requestedLastTwoMaskWords.filter { isZaghbRelated(normalize(it)) }.forEach { word ->
                    maskKeys += normalizeMask(maskLastLetters(word, count = 2))
                }
            }
            return ArabicWordExclusionPolicy(keys, maskKeys, zaghbRootEnabled)
        }

        fun fromAsset(context: Context): ArabicWordExclusionPolicy {
            val entries = context.assets.open(ASSET_NAME).bufferedReader().useLines { it.toList() }
            return fromEntries(entries)
        }

        fun empty(): ArabicWordExclusionPolicy = fromEntries(emptyList())

        /** Ignore diacritics; fold alef/taa only for the exact requested terms. */
        private fun normalizeBlockedWord(word: String): String {
            val normalized = normalize(word)
            val foldedAlef = foldAlefVariants(normalized)
            val foldedContent = foldedAlef.replace('ة', 'ه')
            return when {
                foldedContent == EXPLICIT_CONTENT_KEY -> foldedContent
                foldedAlef == AJLAKH_KEY -> AJLAKH_KEY
                else -> normalized
            }
        }

        private fun normalizeMask(word: String): String = foldAlefVariants(normalize(word))

        private fun foldAlefVariants(word: String): String {
            var needsFold = false
            for (char in word) {
                if (char == 'أ' || char == 'إ' || char == 'آ' || char == 'ٱ' ||
                    char == 'ٲ' || char == 'ٳ' || char == 'ٵ'
                ) {
                    needsFold = true
                    break
                }
            }
            if (!needsFold) return word
            return buildString(word.length) {
                for (char in word) {
                    append(
                        if (char == 'أ' || char == 'إ' || char == 'آ' || char == 'ٱ' ||
                            char == 'ٲ' || char == 'ٳ' || char == 'ٵ'
                        ) 'ا' else char,
                    )
                }
            }
        }

        private fun normalize(word: String): String = buildString(word.length) {
            word.forEach { char -> if (!isArabicDiacritic(char)) append(char) }
        }

        private fun isZaghbRelated(word: String): Boolean {
            val normalized = word.replace("ـ", "")
            return normalized.contains("زغب") || normalized.contains("مزغوب")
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
            policy = ArabicWordExclusionPolicy.fromAsset(context.applicationContext)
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
