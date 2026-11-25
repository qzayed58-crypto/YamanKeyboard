package com.yaman.keyboard.ime

import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Reads only the compressed novel-word slice needed for the active Arabic prefix.
 * No decoded shard is cached: the local decoded list becomes unreachable after the
 * matching suggestion candidates have been returned.
 */
internal class NovelArabicWordShardRepository(
    private val openAsset: (String) -> InputStream,
) {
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
        val excluded = excludedWords.mapTo(hashSetOf()) { it.lowercase(Locale.ROOT) }

        // The full source remains compressed on disk. Stream the relevant shard
        // line-by-line and retain only actual typed-prefix matches, not the shard.
        return runCatching {
            GZIPInputStream(openAsset(relativeAsset)).use { gzip ->
                gzip.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.map(String::trim)
                        .filter(String::isNotEmpty)
                        .filter { isLearnableSuggestionWord(it, Lang.AR) }
                        .filterNot(SharedSuggestionPolicy::containsBlockedWord)
                        .filter { normalizeArabicSuggestionPrefix(it).startsWith(normalizedPrefix) }
                        .filterNot { it.lowercase(Locale.ROOT) in excluded }
                        .distinct()
                        .take(maxCandidates)
                        .toList()
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun codepointHex(char: Char): String = char.code.toString(16).padStart(4, '0')
}
