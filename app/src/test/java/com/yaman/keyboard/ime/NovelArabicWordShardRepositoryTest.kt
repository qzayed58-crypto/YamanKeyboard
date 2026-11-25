package com.yaman.keyboard.ime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelArabicWordShardRepositoryTest {
    @Test
    fun loadsOnlyMatchingTwoLetterSliceAndDoesNotKeepDecodedCache() {
        val path = "novel_words_ar/two/0627_062d.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "أَحمد", "أحسن", "أبجد")))
        val opened = mutableListOf<String>()
        val repository = NovelArabicWordShardRepository { asset ->
            opened += asset
            ByteArrayInputStream(assets.getValue(asset))
        }

        val expected = listOf("أحمد", "أَحمد", "أحسن")
        assertEquals(expected, repository.candidatesForPrefix("أَح", maxCandidates = 4))
        assertEquals(listOf(path), opened)

        assertEquals(expected, repository.candidatesForPrefix("أَح", maxCandidates = 4))
        assertEquals(listOf(path, path), opened)
    }

    @Test
    fun returnsOnlyFullPrefixMatchesAndHonorsCandidateLimit() {
        val path = "novel_words_ar/two/0627_062d.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "أَحمد", "أحسن", "أحمر")))
        val repository = NovelArabicWordShardRepository { ByteArrayInputStream(assets.getValue(it)) }

        assertEquals(listOf("أحمد", "أَحمد"), repository.candidatesForPrefix("أَحمد", maxCandidates = 4))
        assertEquals(listOf("أحمد"), repository.candidatesForPrefix("أَح", maxCandidates = 1))
    }

    @Test
    fun oneLetterPrefixUsesOnlyItsSmallPreview() {
        val path = "novel_words_ar/one/0627.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أحمد", "آية", "إبراهيم", "ابن", "أحمر")))
        val opened = mutableListOf<String>()
        val repository = NovelArabicWordShardRepository { asset ->
            opened += asset
            ByteArrayInputStream(assets.getValue(asset))
        }

        assertEquals(listOf("أحمد", "آية", "إبراهيم"), repository.candidatesForPrefix("أ", maxCandidates = 3))
        assertEquals(listOf(path), opened)
    }

    @Test
    fun invalidOrBlockedEntriesAreNotReturned() {
        val path = "novel_words_ar/two/0645_0646.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("معرص", "منير", "منير جدا")))
        val repository = NovelArabicWordShardRepository { ByteArrayInputStream(assets.getValue(it)) }

        assertEquals(listOf("منير"), repository.candidatesForPrefix("من", maxCandidates = 4))
    }

    @Test
    fun novelWordsReachTheKeyboardSuggestionRowAndRespectExactDiacritics() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("إبراهيم", "أَبرار")))
        val repository = NovelArabicWordShardRepository { ByteArrayInputStream(assets.getValue(it)) }
        val engine = SuggestionEngine.defaultForTests(novelArabicWords = repository)

        val suggestions = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR)

        assertTrue(suggestions.contains("إبراهيم"))
        assertTrue(suggestions.contains("أَبرار"))
    }

    @Test
    fun novelWordIsNotForcedWhenBaselineCorpusAlreadyHasFourMatches() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("إبراهيم")))
        val repository = NovelArabicWordShardRepository { ByteArrayInputStream(assets.getValue(it)) }
        val engine = SuggestionEngine.defaultForTests(
            novelArabicWords = repository,
            arabicCorpusWords = listOf("أبجد", "أبصار", "أبناء", "أبراج"),
        )

        val suggestions = engine.suggest(prefix = "أب", beforeWord = "", language = Lang.AR, maxSuggestions = 7)

        assertTrue(suggestions.containsAll(listOf("أبجد", "أبصار", "أبناء", "أبراج")))
        assertTrue(!suggestions.contains("إبراهيم"))
    }

    @Test
    fun usersLearnedWordRanksAboveBaselineAndNovelCorpusCandidates() {
        val path = "novel_words_ar/two/0627_0628.txt.gz"
        val assets = mapOf(path to gzipLines(listOf("أبرار")))
        val repository = NovelArabicWordShardRepository { ByteArrayInputStream(assets.getValue(it)) }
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

    private fun gzipLines(lines: List<String>): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(lines.joinToString("\n"))
            writer.write("\n")
        }
        return output.toByteArray()
    }
}
