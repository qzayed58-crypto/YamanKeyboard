package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Offline suggestions combining bundled English vocabulary with on-device learned words and context. */
class SuggestionEngine private constructor(
    private val words: List<String>,
    private val nextWords: Map<String, List<String>>,
) {
    fun suggest(
        prefix: String,
        beforeWord: String,
        learned: Map<String, Int> = emptyMap(),
        enabled: Boolean = true,
        learnedNextWords: Map<String, Map<String, Int>> = emptyMap(),
        includeBundledEnglish: Boolean = true,
    ): List<String> {
        val p = prefix.lowercase(Locale.ROOT)
        val contextWords = WORD_REGEX.findAll(beforeWord).map { it.value.lowercase(Locale.ROOT) }.toList()
        val previous = contextWords.lastOrNull().orEmpty()
        val previousTwo = if (contextWords.size > 1) contextWords.takeLast(2).joinToString(" ") else previous
        val sentence = beforeWord.trimEnd()
        val sentenceStart = sentence.isEmpty() || sentence.endsWith('.') || sentence.endsWith('!') ||
            sentence.endsWith('?') || sentence.endsWith('؟') || sentence.endsWith('۔') || sentence.endsWith('\n')
        val scores = linkedMapOf<String, Double>()

        fun add(word: String, score: Double) {
            val candidate = word.lowercase(Locale.ROOT)
            if (candidate.isBlank() || (p.isNotEmpty() && !candidate.startsWith(p)) ||
                (p.isEmpty() && candidate == previous)) return
            scores[candidate] = (scores[candidate] ?: 0.0) + score
        }

        if (enabled) {
            if (p.isEmpty()) {
                if (previousTwo.isNotEmpty()) {
                    learnedNextWords[previousTwo].orEmpty().forEach { (word, count) -> add(word, 280.0 + count.coerceAtMost(50) * 8.0) }
                }
                if (previous.isNotEmpty() && previous != previousTwo) {
                    learnedNextWords[previous].orEmpty().forEach { (word, count) -> add(word, 220.0 + count.coerceAtMost(50) * 6.0) }
                }
            } else {
                learnedNextWords[previousTwo].orEmpty().forEach { (word, count) -> add(word, 70.0 + count.coerceAtMost(50) * 5.0) }
                if (previous.isNotEmpty() && previous != previousTwo) {
                    learnedNextWords[previous].orEmpty().forEach { (word, count) -> add(word, 50.0 + count.coerceAtMost(50) * 4.0) }
                }
            }
        }

        if (includeBundledEnglish) {
            if (p.isEmpty()) {
                if (!sentenceStart && previousTwo.isNotEmpty()) {
                    nextWords[previousTwo].orEmpty().forEachIndexed { i, word -> add(word, 160.0 - 12 * i) }
                }
                val key = if (sentenceStart) "^" else previous
                nextWords[key].orEmpty().forEachIndexed { i, word -> add(word, 110.0 - 10 * i) }
                if (scores.size < 3) words.take(12).forEachIndexed { i, word -> add(word, 30.0 - i) }
            } else {
                var matches = 0
                for ((index, word) in words.withIndex()) {
                    if (word.startsWith(p)) {
                        add(word, (50.0 - 3.5 * (kotlin.math.ln(index + 1.0) / kotlin.math.ln(2.0))).coerceAtLeast(3.0))
                        matches++
                        if (matches >= 40) break
                    }
                }
            }
        }

        if (enabled) learned.forEach { (word, count) ->
            val normalized = word.lowercase(Locale.ROOT)
            if (normalized.startsWith(p) && (p.isNotEmpty() || count >= 2)) {
                add(normalized, 36.0 + count.coerceAtMost(100) * 6.0)
            }
        }

        return scores.entries.sortedByDescending { it.value }.take(3).map { format(it.key, prefix, sentenceStart) }
    }

    private fun format(word: String, prefix: String, sentenceStart: Boolean): String {
        if (word == "i" || word.startsWith("i'")) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        if (prefix.isNotEmpty()) {
            if (prefix.length > 1 && prefix == prefix.uppercase(Locale.ROOT)) return word.uppercase(Locale.ROOT)
            if (prefix[0].isUpperCase()) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        } else if (sentenceStart) return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        return word
    }

    companion object {
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")

        fun load(context: Context): SuggestionEngine {
            val words = runCatching {
                context.assets.open("suggestion_words.txt").bufferedReader().useLines { it.toList() }
            }.getOrDefault(listOf("the", "to", "and", "of", "a", "in", "i", "is", "for", "that", "you", "it"))
            val next = runCatching {
                val text = context.assets.open("next_words.json").bufferedReader().use { it.readText() }
                val obj = JSONObject(text)
                buildMap<String, List<String>> {
                    obj.keys().forEach { key ->
                        val arr = obj.getJSONArray(key)
                        put(key, (0 until arr.length()).map { arr.getString(it) })
                    }
                }
            }.getOrDefault(emptyMap())
            return SuggestionEngine(words, next)
        }

        fun defaultForTests() = SuggestionEngine(
            listOf("the", "to", "there", "their", "then", "this", "thanks", "think", "hello", "help", "world", "work"),
            mapOf("^" to listOf("i", "the", "what"), "i" to listOf("am", "have", "was"), "thank you" to listOf("for", "so", "very")),
        )
    }
}
