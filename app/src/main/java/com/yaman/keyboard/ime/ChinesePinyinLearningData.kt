package com.yaman.keyboard.ime

import org.json.JSONObject
import java.util.LinkedHashMap

internal data class ChinesePinyinSelection(
    val character: String,
    val inputKey: String,
    val syllable: ChinesePinyinSyllable,
)

/** On-device personal single-Hanzi Pinyin choices; this data is intentionally never synced. */
internal class ChinesePinyinLearningData(
    private val maxKeys: Int = DEFAULT_MAX_KEYS,
    private val maxChoicesPerKey: Int = DEFAULT_MAX_CHOICES_PER_KEY,
    private val wordExclusionPolicy: () -> ArabicWordExclusionPolicy = { ArabicWordExclusionPolicyProvider.current() },
) {
    private val wordsByPinyin = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    private val nextSyllablesByPinyin = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    private val contextChoicesByContext = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    private val contextSentenceCounts = LinkedHashMap<String, Int>()
    private val pendingContextChoices = LinkedHashMap<String, String>()
    private var clearedAt = 0L

    fun rememberChoice(input: String, word: String): Boolean {
        val keys = keysForInput(input)
        if (keys.isEmpty() || !isSafeChineseWord(word)) return false
        keys.forEach { key -> rememberRanked(wordsByPinyin, key, word.trim()) }
        return true
    }

    fun rememberNextSyllable(firstInput: String, secondInput: String, character: String): Boolean {
        val firstKeys = keysForInput(firstInput)
        val secondKey = ChinesePinyinIndex.canonicalInputKey(secondInput) ?: return false
        if (firstKeys.isEmpty() || !isSingleHanCharacter(character) || !isSafeChineseWord(character)) return false
        firstKeys.forEach { key -> rememberRanked(nextSyllablesByPinyin, key, "$secondKey|$character") }
        return true
    }

    fun rememberContextChoice(context: String, character: String): Boolean {
        val key = safeContextKey(context) ?: return false
        if (!isValidContextChoice(key, character)) return false
        pendingContextChoices[key] = character
        return true
    }

    /** Finalizes one sentence; a context choice becomes learnable only on its second sentence occurrence. */
    fun completeSentence(): Boolean {
        if (pendingContextChoices.isEmpty()) return false
        val completed = pendingContextChoices.toMap()
        pendingContextChoices.clear()
        completed.forEach { (context, character) ->
            val previous = contextSentenceCounts.remove(context) ?: 0
            if (previous > 0) rememberRanked(contextChoicesByContext, context, character)
            contextSentenceCounts[context] = (previous + 1).coerceAtMost(1000)
        }
        while (contextSentenceCounts.size > maxKeys) contextSentenceCounts.remove(contextSentenceCounts.keys.first())
        return true
    }

    fun discardPendingSentence() {
        pendingContextChoices.clear()
    }

    fun suggestionsForContext(
        context: String,
        fallback: List<String> = defaultSuggestionsForContext(context),
        maxSuggestions: Int = DEFAULT_MAX_CHOICES_PER_KEY,
    ): List<String> {
        val key = safeContextKey(context) ?: return fallback.asSequence()
            .filter { isSingleHanCharacter(it) && isSafeChineseWord(it) }
            .distinctBy { suggestionIdentityKey(it, Lang.ZH) }
            .take(maxSuggestions.coerceAtLeast(0))
            .toList()
        val learned = contextChoicesByContext[key].orEmpty().entries
            .sortedByDescending(Map.Entry<String, Int>::value)
            .map(Map.Entry<String, Int>::key)
            .filter { isSingleHanCharacter(it) && isSafeChineseWord(it) }
        val ordered = LinkedHashMap<String, String>()
        (learned + fallback).forEach { candidate ->
            if (isSingleHanCharacter(candidate) && isSafeChineseWord(candidate)) {
                ordered.putIfAbsent(suggestionIdentityKey(candidate, Lang.ZH), candidate)
            }
        }
        return ordered.values.take(maxSuggestions.coerceAtLeast(0))
    }

    fun wordsFor(input: String): List<String> = keysForInput(input)
        .flatMap { wordsByPinyin[it].orEmpty().entries.sortedByDescending(Map.Entry<String, Int>::value).map(Map.Entry<String, Int>::key) }
        .distinctBy { suggestionIdentityKey(it, Lang.ZH) }
        .filter(::isSafeChineseWord)
        .take(maxChoicesPerKey)

    fun preferredNextSyllable(input: String): ChinesePinyinNextChoice? {
        for (key in keysForInput(input)) {
            val chosen = nextSyllablesByPinyin[key].orEmpty().entries.maxByOrNull(Map.Entry<String, Int>::value)
                ?: continue
            val parts = chosen.key.split('|', limit = 2)
            if (parts.size != 2 || !isSafePinyinKey(parts[0]) || !isSafeChineseWord(parts[1]) || !isSingleHanCharacter(parts[1])) continue
            return ChinesePinyinNextChoice(parts[0], parts[1])
        }
        return null
    }

    /** Loads and prunes malformed or excluded entries. Returns true when stored data was rejected. */
    fun load(serialized: String?): Boolean {
        wordsByPinyin.clear()
        nextSyllablesByPinyin.clear()
        contextChoicesByContext.clear()
        contextSentenceCounts.clear()
        pendingContextChoices.clear()
        clearedAt = 0L
        var rejected = false
        val root = runCatching { JSONObject(serialized ?: "{}") }.getOrNull() ?: return serialized != null
        if (root.has("clearedAt")) {
            val rawClearTime = root.opt("clearedAt") as? Number
            val clearTime = rawClearTime?.toDouble()
            if (clearTime == null || !clearTime.isFinite() || clearTime < 0 || clearTime % 1.0 != 0.0) rejected = true
            else clearedAt = clearTime.toLong()
        }
        val words = root.optJSONObject("words")
        val next = root.optJSONObject("next")
        val contexts = root.optJSONObject("contexts")
        val contextCounts = root.optJSONObject("contextSentenceCounts")
        if (root.has("words") && words == null) rejected = true
        if (root.has("next") && next == null) rejected = true
        if (root.has("contexts") && contexts == null) rejected = true
        if (root.has("contextSentenceCounts") && contextCounts == null) rejected = true
        rejected = readChoices(words, wordsByPinyin) || rejected
        rejected = readChoices(next, nextSyllablesByPinyin, nextSyllableValues = true) || rejected
        rejected = readContextChoices(contexts) || rejected
        rejected = readContextSentenceCounts(contextCounts) || rejected
        return rejected
    }

    fun serialize(): String = JSONObject()
        .put("words", choicesAsJson(wordsByPinyin))
        .put("next", choicesAsJson(nextSyllablesByPinyin))
        .put("contexts", choicesAsJson(contextChoicesByContext))
        .put("contextSentenceCounts", JSONObject(contextSentenceCounts as Map<*, *>))
        .put("clearedAt", clearedAt)
        .toString()

    fun clear() {
        wordsByPinyin.clear()
        nextSyllablesByPinyin.clear()
        contextChoicesByContext.clear()
        contextSentenceCounts.clear()
        pendingContextChoices.clear()
        clearedAt = maxOf(System.currentTimeMillis(), clearedAt + 1)
    }

    private fun readContextSentenceCounts(source: JSONObject?): Boolean {
        if (source == null) return false
        var rejected = false
        val valid = mutableListOf<Pair<String, Int>>()
        val keys = source.keys()
        while (keys.hasNext()) {
            val rawContext = keys.next()
            val context = safeContextKey(rawContext)
            val rawCount = source.opt(rawContext) as? Number
            val count = rawCount?.toDouble()
            if (context == null || count == null || !count.isFinite() || count % 1.0 != 0.0 || count !in 1.0..1000.0) {
                rejected = true
                continue
            }
            valid += context to count.toInt()
        }
        if (valid.size > maxKeys) rejected = true
        valid.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            .take(maxKeys).forEach { (context, count) -> contextSentenceCounts[context] = count }
        return rejected
    }

    private fun readContextChoices(source: JSONObject?): Boolean {
        if (source == null) return false
        var rejected = false
        val validContexts = mutableListOf<Pair<String, LinkedHashMap<String, Int>>>()
        val keys = source.keys()
        while (keys.hasNext()) {
            val rawContext = keys.next()
            val context = safeContextKey(rawContext)
            val values = source.optJSONObject(rawContext)
            if (context == null || values == null) {
                rejected = true
                continue
            }
            val ranked = mutableListOf<Pair<String, Int>>()
            val choiceKeys = values.keys()
            while (choiceKeys.hasNext()) {
                val character = choiceKeys.next()
                if (!isValidContextChoice(context, character)) {
                    rejected = true
                    continue
                }
                val rawRank = values.opt(character) as? Number
                val rank = rawRank?.toDouble()
                if (rank == null || !rank.isFinite() || rank % 1.0 != 0.0 || rank !in 1.0..1000.0) {
                    rejected = true
                    continue
                }
                ranked += character to rank.toInt()
            }
            if (ranked.size > maxChoicesPerKey) rejected = true
            val choices = linkedMapOf<String, Int>()
            ranked.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
                .take(maxChoicesPerKey).forEach { (character, rank) -> choices[character] = rank }
            if (choices.isNotEmpty()) validContexts += context to choices
        }
        if (validContexts.size > maxKeys) rejected = true
        validContexts.sortedWith(compareByDescending<Pair<String, LinkedHashMap<String, Int>>> { it.second.values.maxOrNull() ?: 0 }
            .thenBy { it.first })
            .take(maxKeys).forEach { (context, choices) -> contextChoicesByContext[context] = choices }
        return rejected
    }

    private fun readChoices(
        source: JSONObject?,
        target: LinkedHashMap<String, LinkedHashMap<String, Int>>,
        nextSyllableValues: Boolean = false,
    ): Boolean {
        if (source == null) return false
        var rejected = false
        val validKeys = mutableListOf<Pair<String, LinkedHashMap<String, Int>>>()
        val keys = source.keys()
        while (keys.hasNext()) {
            val pinyin = keys.next()
            if (!isSafePinyinKey(pinyin)) {
                rejected = true
                continue
            }
            val values = source.optJSONObject(pinyin)
            if (values == null) {
                rejected = true
                continue
            }
            val rankedChoices = mutableListOf<Pair<String, Int>>()
            val choiceKeys = values.keys()
            while (choiceKeys.hasNext()) {
                val stored = choiceKeys.next()
                val validValue = if (nextSyllableValues) {
                    val parts = stored.split('|', limit = 2)
                    if (parts.size != 2 || !isSafePinyinKey(parts[0]) || !isSingleHanCharacter(parts[1]) || !isSafeChineseWord(parts[1])) {
                        rejected = true
                        continue
                    }
                    stored
                } else {
                    if (!isSafeChineseWord(stored)) {
                        rejected = true
                        continue
                    }
                    stored
                }
                if (validValue == null) continue
                val rawRank = values.opt(stored) as? Number
                val rank = rawRank?.toDouble()
                if (rank == null || !rank.isFinite() || rank % 1.0 != 0.0 || rank !in 1.0..1000.0) {
                    rejected = true
                    continue
                }
                rankedChoices += validValue to rank.toInt()
            }
            if (rankedChoices.size > maxChoicesPerKey) rejected = true
            val choices = linkedMapOf<String, Int>()
            rankedChoices.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
                .take(maxChoicesPerKey).forEach { (value, rank) -> choices[value] = rank }
            if (choices.isNotEmpty()) validKeys += pinyin to choices
        }
        if (validKeys.size > maxKeys) rejected = true
        validKeys.sortedWith(compareByDescending<Pair<String, LinkedHashMap<String, Int>>> { it.second.values.maxOrNull() ?: 0 }
            .thenBy { it.first })
            .take(maxKeys).forEach { (pinyin, choices) -> target[pinyin] = choices }
        return rejected
    }

    private fun choicesAsJson(source: LinkedHashMap<String, LinkedHashMap<String, Int>>): JSONObject = JSONObject().also { output ->
        source.forEach { (pinyin, choices) -> output.put(pinyin, JSONObject(choices as Map<*, *>)) }
    }

    private fun rememberRanked(
        target: LinkedHashMap<String, LinkedHashMap<String, Int>>,
        pinyin: String,
        value: String,
    ) {
        val choices = target.remove(pinyin) ?: linkedMapOf()
        val identity = if (value.contains('|')) value else suggestionIdentityKey(value, Lang.ZH)
        val previous = choices.keys.firstOrNull { stored ->
            val storedIdentity = if (stored.contains('|')) {
                val parts = stored.split('|', limit = 2)
                if (parts.size == 2) "${parts[0]}|${suggestionIdentityKey(parts[1], Lang.ZH)}" else stored
            } else suggestionIdentityKey(stored, Lang.ZH)
            storedIdentity == identity || (value.contains('|') && stored == value)
        }
        if (previous != null) choices.remove(previous)
        if (choices.values.maxOrNull() ?: 0 >= 999) {
            choices.entries.forEach { entry -> entry.setValue((entry.value / 2).coerceAtLeast(1)) }
        }
        val rank = (choices.values.maxOrNull() ?: 0) + 1
        choices[value] = rank.coerceAtMost(1000)
        while (choices.size > maxChoicesPerKey) {
            choices.minByOrNull(Map.Entry<String, Int>::value)?.key?.let(choices::remove) ?: break
        }
        target[pinyin] = choices
        while (target.size > maxKeys) target.remove(target.keys.first())
    }

    private fun keysForInput(input: String): List<String> {
        val exact = ChinesePinyinIndex.canonicalInputKey(input) ?: return emptyList()
        val letters = ChinesePinyinIndex.canonicalLettersKey(input)
        return listOfNotNull(exact, letters).distinct()
    }

    private fun safeContextKey(context: String): String? {
        val candidate = context.trim()
        val count = candidate.codePointCount(0, candidate.length)
        if (count != MAX_CONTEXT_CHARACTERS) return null
        var offset = 0
        repeat(count) {
            val next = candidate.offsetByCodePoints(offset, 1)
            if (!isSingleHanCharacter(candidate.substring(offset, next))) return null
            offset = next
        }
        if (SharedSuggestionPolicy.containsBlockedWord(candidate) || wordExclusionPolicy().isBlockedWord(candidate)) return null
        return candidate
    }

    private fun isValidContextChoice(context: String, character: String): Boolean =
        isSingleHanCharacter(character) && isSafeChineseWord(character) &&
            (character != PLURAL_PRONOUN_SUFFIX || context in PLURAL_PRONOUN_CONTEXTS)

    private fun isSafeChineseWord(word: String): Boolean {
        val candidate = word.trim()
        return isSingleHanCharacter(candidate) && isLearnableSuggestionWord(candidate, Lang.ZH) &&
            !SharedSuggestionPolicy.containsBlockedWord(candidate) &&
            !wordExclusionPolicy().isBlockedWord(candidate)
    }

    private fun isSafePinyinKey(key: String): Boolean =
        key.isNotBlank() && key.all { it in 'a'..'z' || it in '1'..'5' } &&
            ChinesePinyinIndex.canonicalInputKey(key) == key

    companion object {
        const val DEFAULT_MAX_KEYS = 256
        const val DEFAULT_MAX_CHOICES_PER_KEY = 7
        const val MAX_CONTEXT_CHARACTERS = 1
        const val PLURAL_PRONOUN_SUFFIX = "们"
        val INITIAL_SUGGESTIONS = listOf("我", "你", "他", "你好")
        val CONTEXT_FALLBACK_SUGGESTIONS = listOf("很", "是", "不", "没", "爱", "去", "的")
        private val PLURAL_PRONOUN_CONTEXTS = setOf("我", "你", "他")

        fun defaultSuggestionsForContext(context: String): List<String> =
            if (context == "我" || context == "你" || context == "他") {
                listOf(PLURAL_PRONOUN_SUFFIX, "很", "是", "不", "没", "爱", "去")
            } else {
                CONTEXT_FALLBACK_SUGGESTIONS
            }
    }
}
