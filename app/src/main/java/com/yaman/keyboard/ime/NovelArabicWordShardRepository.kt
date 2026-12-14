package com.yaman.keyboard.ime

import java.io.InputStream
import java.util.LinkedHashMap
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Reads the novel vocabulary shards. Classification note only: SuggestionEngine folds
 * every word from here into its single Arabic pool at load time via [allWords];
 * [candidatesForPrefix] remains for direct shard lookups and tests.
 */
internal class NovelArabicWordShardRepository(
    private val openAsset: (String) -> InputStream,
    private val listShardAssets: () -> List<String> = { emptyList() },
) {
    private data class CachedWord(val text: String, val identity: String)

    private val decodedShards = object : LinkedHashMap<String, List<CachedWord>>(MAX_CACHED_SHARDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CachedWord>>?): Boolean =
            size > MAX_CACHED_SHARDS
    }

    fun candidatesForPrefix(
        prefix: String,
        maxCandidates: Int = 4,
        excludedWords: Set<String> = emptySet(),
    ): List<String> {
        if (maxCandidates <= 0) return emptyList()
        val normalizedPrefix = normalizeArabicSuggestionPrefix(prefix)
        if (normalizedPrefix.isEmpty() || !isSuggestionLanguageText(normalizedPrefix, Lang.AR)) {
            return emptyList()
        }

        val prefixChars = normalizedPrefix.toList()
        val relativeAsset = if (prefixChars.size == 1) {
            "novel_words_ar/one/${codepointHex(prefixChars[0])}.txt.gz"
        } else {
            "novel_words_ar/two/${codepointHex(prefixChars[0])}_${codepointHex(prefixChars[1])}.txt.gz"
        }
        val excluded = excludedWords.mapTo(hashSetOf()) { normalizeArabicSuggestionPrefix(it) }
        val shard = decodedShard(relativeAsset)

        return shard.asSequence()
            .filter { it.identity.startsWith(normalizedPrefix) }
            .filterNot { it.identity in excluded }
            .map { it.text }
            .distinct()
            .take(maxCandidates)
            .toList()
    }

    /**
     * Every word in every shard, in shard order. Called once from the engine's
     * background full-load path; decoding all shards there replaces the old
     * per-prefix lazy reads during typing.
     */
    fun allWords(): List<String> = listShardAssets()
        .flatMap { asset -> decodedShard(asset).map { it.text } }
        .distinct()

    @Synchronized
    private fun decodedShard(relativeAsset: String): List<CachedWord> = decodedShards[relativeAsset] ?: runCatching {
        GZIPInputStream(openAsset(relativeAsset)).use { gzip ->
            gzip.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map(String::trim)
                    .filter(String::isNotEmpty)
                    .filter { isLearnableSuggestionWord(it, Lang.AR) }
                    .filterNot(SharedSuggestionPolicy::containsBlockedWord)
                    .map { CachedWord(it, normalizeArabicSuggestionPrefix(it)) }
                    .toList()
            }
        }
    }.getOrDefault(emptyList()).also { decodedShards[relativeAsset] = it }

    private fun codepointHex(char: Char): String = char.code.toString(16).padStart(4, '0')

    companion object {
        private const val MAX_CACHED_SHARDS = 2
    }
}
