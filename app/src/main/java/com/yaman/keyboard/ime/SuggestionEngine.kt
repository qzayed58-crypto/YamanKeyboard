package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONObject

/** Small offline suggestion engine backed by the preview's bundled English data. */
class SuggestionEngine private constructor(
    private val words: List<String>,
    private val nextWords: Map<String, List<String>>,
) {
    fun suggest(prefix: String, beforeWord: String, learned: Map<String, Int> = emptyMap(), enabled: Boolean = true): List<String> {
        val p = prefix.lowercase()
        val sentence = beforeWord.trimEnd()
        val sentenceStart = sentence.isEmpty() || sentence.endsWith('.') || sentence.endsWith('!') ||
            sentence.endsWith('?') || sentence.endsWith('\n')
        val previous = Regex("[A-Za-z][A-Za-z']*").findAll(sentence).map { it.value.lowercase() }.toList()
        val prev = previous.lastOrNull().orEmpty()
        val prev2 = if (previous.size > 1) previous[previous.lastIndex - 1] else ""
        val scores = linkedMapOf<String, Double>()
        fun add(word: String, score: Double) {
            val w = word.lowercase()
            if (w.isBlank() || (p.isNotEmpty() && !w.startsWith(p)) || (p.isEmpty() && w == prev)) return
            scores[w] = (scores[w] ?: 0.0) + score
        }
        if (p.isEmpty()) {
            if (!sentenceStart && prev2.isNotEmpty()) nextWords["$prev2 $prev"].orEmpty().forEachIndexed { i, w -> add(w, 160.0 - 12 * i) }
            val key = if (sentenceStart) "^" else prev
            nextWords[key].orEmpty().forEachIndexed { i, w -> add(w, 110.0 - 10 * i) }
            if (scores.size < 3) words.take(12).forEachIndexed { i, w -> add(w, 30.0 - i) }
        } else {
            var matches = 0
            for ((i, word) in words.withIndex()) {
                if (word.startsWith(p)) {
                    add(word, (50.0 - 3.5 * (kotlin.math.ln(i + 1.0) / kotlin.math.ln(2.0))).coerceAtLeast(3.0))
                    matches++
                    if (matches >= 40) break
                }
            }
        }
        if (enabled) learned.forEach { (word, count) ->
            if (word.startsWith(p) || (p.isEmpty() && count >= 2)) add(word, (8.0 * count).coerceAtMost(120.0))
        }
        val result = scores.entries.sortedByDescending { it.value }.take(3).map { it.key }
        return result.map { format(it, prefix, sentenceStart) }
    }

    private fun format(word: String, prefix: String, sentenceStart: Boolean): String {
        if (word == "i" || word.startsWith("i'")) return word.replaceFirstChar { it.uppercase() }
        if (prefix.isNotEmpty()) {
            if (prefix.length > 1 && prefix == prefix.uppercase()) return word.uppercase()
            if (prefix[0].isUpperCase()) return word.replaceFirstChar { it.uppercase() }
        } else if (sentenceStart) return word.replaceFirstChar { it.uppercase() }
        return word
    }

    companion object {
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
