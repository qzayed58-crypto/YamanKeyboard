package com.yaman.keyboard.ime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelArabicWordShardRepositoryTest {
    @Test
    fun loadsOnlyMatchingTwoLetterSliceAndReusesItsDecodedCache() {
        val path = "novel_words_ar/two/0627_062d.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "أَحمد", "أحسن", "أبجد")))
        val opened = mutableListOf<String>()
        val repository = NovelArabicWordShardRepository(openAsset = { asset ->
            opened += asset
            ByteArrayInputStream(assets.getValue(asset))
        })

        val expected = listOf("أحمد", "أَحمد", "أحسن")
        assertEquals(expected, repository.candidatesForPrefix("أَح", maxCandidates = 4))
        assertEquals(listOf(path), opened)

        assertEquals(expected, repository.candidatesForPrefix("أَح", maxCandidates = 4))
        assertEquals(listOf(path), opened)
    }

    @Test
    fun returnsOnlyFullPrefixMatchesAndHonorsCandidateLimit() {
        val path = "novel_words_ar/two/0627_062d.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "أَحمد", "أحسن", "أحمر")))
        val repository = NovelArabicWordShardRepository(openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) })

        assertEquals(listOf("أحمد", "أَحمد"), repository.candidatesForPrefix("أَحمد", maxCandidates = 4))
        assertEquals(listOf("أحمد"), repository.candidatesForPrefix("أَح", maxCandidates = 1))
    }

    @Test
    fun oneLetterPrefixUsesOnlyItsSmallPreview() {
        val path = "novel_words_ar/one/0627.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "آية", "إبراهيم", "ابن", "أحمر")))
        val opened = mutableListOf<String>()
        val repository = NovelArabicWordShardRepository(openAsset = { asset ->
            opened += asset
            ByteArrayInputStream(assets.getValue(asset))
        })

        assertEquals(listOf("أحمد", "آية", "إبراهيم"), repository.candidatesForPrefix("أ", maxCandidates = 3))
        assertEquals(listOf(path), opened)
    }

    @Test
    fun invalidOrBlockedEntriesAreNotReturned() {
        val path = "novel_words_ar/two/0645_0646.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("معرص", "منير", "منير جدا")))
        val repository = NovelArabicWordShardRepository(openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) })

        assertEquals(listOf("منير"), repository.candidatesForPrefix("من", maxCandidates = 4))
    }

    @Test
    fun novelWordsReachTheKeyboardSuggestionRowAndRespectExactDiacritics() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("إبراهيم", "أَبرار")))
        val repository = NovelArabicWordShardRepository(
            openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) },
            listShardAssets = { listOf(path) },
        )
        val engine = SuggestionEngine.defaultForTests(novelArabicWords = repository)

        val suggestions = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR)

        assertTrue(suggestions.contains("إبراهيم"))
        assertTrue(suggestions.contains("أَبرار"))
    }

    @Test
    fun novelWordFillsRemainingSlotWhenBaselineCorpusAlreadyHasFourMatches() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("إبراهيم")))
        val repository = NovelArabicWordShardRepository(
            openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) },
            listShardAssets = { listOf(path) },
        )
        val engine = SuggestionEngine.defaultForTests(
            novelArabicWords = repository,
            arabicCorpusWords = listOf("أبجد", "أبصار", "أبناء", "أبراج"),
        )

        val suggestions = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR, maxSuggestions = 7)

        assertTrue(suggestions.containsAll(listOf("أبجد", "أبصار", "أبناء", "أبراج")))
        assertEquals(listOf("أبجد", "أبصار", "أبناء", "أبراج"), suggestions.take(4))
        assertTrue(suggestions.contains("إبراهيم"))
    }

    @Test
    fun usersLearnedWordRanksAboveBaselineAndNovelCorpusCandidates() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أبرار")))
        val repository = NovelArabicWordShardRepository(
            openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) },
            listShardAssets = { listOf(path) },
        )
        val engine = SuggestionEngine.defaultForTests(
            novelArabicWords = repository,
            arabicCorpusWords = listOf("أبجد"),
        )

        val suggestions = engine.suggest(
            prefix = "أب",
            beforeWord = "",
            learned = mapOf("أبناء" to 1),
            language = Lang.AR,
            maxSuggestions = 7,
        )

        assertEquals("أبناء", suggestions.first())
    }

    @Test
    fun matchingNovelPrefixFillsSevenSlotsAndLongerMismatchingPrefixReturnsNone() {
        val words = listOf("أبرار", "أبراج", "أبصار", "أبناء", "أبجد", "أبهر", "أبلة", "أبكم")
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(words))
        val repository = NovelArabicWordShardRepository(
            openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) },
            listShardAssets = { listOf(path) },
        )
        val engine = SuggestionEngine.defaultForTests(novelArabicWords = repository)

        val broadPrefix = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(7, broadPrefix.size)
        assertTrue(broadPrefix.all { normalizeArabicSuggestionPrefix(it).startsWith(normalizeArabicSuggestionPrefix("أب")) })

        val narrowerPrefix = engine.suggest(prefix = "أبر", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(listOf("أبرار", "أبراج"), narrowerPrefix)

        val unknownPrefix = engine.suggest(prefix = "أبز", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(unknownPrefix.isEmpty())

        val afterBackspace = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(broadPrefix, afterBackspace)
    }

    @Test
    fun decodedCacheEvictsTheLeastRecentlyUsedShardAfterTwoUniqueSlices() {
        val first = "novel_words_ar/two/0627_0628.txt.gz"
        val second = "novel_words_ar/two/0645_0646.txt.gz"
        val third = "novel_words_ar/two/0643_062a.txt.gz"
        val assets = mapOf(
            first to gzipLines(listOf("أبجد")),
            second to gzipLines(listOf("منير")),
            third to gzipLines(listOf("كتاب")),
        )
        val opened = mutableListOf<String>()
        val repository = NovelArabicWordShardRepository(openAsset = { asset ->
            opened += asset
            ByteArrayInputStream(assets.getValue(asset))
        })

        assertEquals(listOf("أبجد"), repository.candidatesForPrefix("أب"))
        assertEquals(listOf("منير"), repository.candidatesForPrefix("من"))
        assertEquals(listOf("أبجد"), repository.candidatesForPrefix("أب"))
        assertEquals(listOf("كتاب"), repository.candidatesForPrefix("كت"))
        assertEquals(listOf("أبجد"), repository.candidatesForPrefix("أب"))
        assertEquals(listOf(first, second, third), opened)

        assertEquals(listOf("منير"), repository.candidatesForPrefix("من"))
        assertEquals(listOf(first, second, third, second), opened)
    }

    @Test
    fun allWordsReadsEveryListedShardOnceForTheUnifiedPool() {
        val first = "novel_words_ar/one/0627.txt.gz"
        val second = "novel_words_ar/two/0627_062d.txt.gz"
        val assets = mapOf(
            first to gzipLines(listOf("أحمد", "ابن")),
            second to gzipLines(listOf("أحمد", "أحسن")),
        )
        val repository = NovelArabicWordShardRepository(
            openAsset = { asset -> ByteArrayInputStream(assets.getValue(asset)) },
            listShardAssets = { listOf(first, second) },
        )
        assertEquals(listOf("أحمد", "ابن", "أحسن"), repository.allWords())
    }

    private fun gzipLines(lines: List<String>): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(lines.joinToString("\n"))
            writer.write("\n")
        }
        return output.toByteArray()
    }
}
