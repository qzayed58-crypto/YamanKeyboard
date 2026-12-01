package com.yaman.keyboard.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSuggestionAssetIntegrationTest {
    @Test
    fun turkishBundledAssetFeedsFourAndSevenImmediateSuggestions() {
        val root = findRepositoryRoot()
        val words = File(root, "app/src/main/assets/suggestion_words_tr.txt").readLines(Charsets.UTF_8)
        assertEquals(420_314, words.size)
        assertTrue(words.none(SharedSuggestionPolicy::containsBlockedWord))

        val engine = SuggestionEngine.defaultForTests(turkishWords = words)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.TR))
        listOf(4, 7).forEach { limit ->
            val candidates = engine.suggest("m", "", enabled = false, language = Lang.TR, maxSuggestions = limit)
            assertEquals("Turkish must return $limit bundled candidates before any download", limit, candidates.size)
            assertTrue(candidates.all { normalizeSuggestionText(it, Lang.TR).startsWith("m") })
            assertTrue(candidates.all { isSuggestionLanguageText(it, Lang.TR) })
        }
    }

    @Test
    fun indonesianBundledAssetFeedsFourAndSevenImmediateSuggestions() {
        val root = findRepositoryRoot()
        val words = File(root, "app/src/main/assets/suggestion_words_id.txt").readLines(Charsets.UTF_8)
        assertEquals(81_024, words.size)
        assertTrue(words.none(SharedSuggestionPolicy::containsBlockedWord))

        val engine = SuggestionEngine.defaultForTests(indonesianWords = words)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ID))
        listOf(4, 7).forEach { limit ->
            val candidates = engine.suggest("m", "", enabled = false, language = Lang.ID, maxSuggestions = limit)
            assertEquals("Indonesian must return $limit bundled candidates before any download", limit, candidates.size)
            assertTrue(candidates.all { normalizeSuggestionText(it, Lang.ID).startsWith("m") })
            assertTrue(candidates.all { isSuggestionLanguageText(it, Lang.ID) })
        }
    }

    @Test
    fun expandedTurkishAndIndonesianListsAreBundledInSourceOrderWithoutDuplicates() {
        val root = findRepositoryRoot()
        assertAssetMatchesSource(
            root = root,
            language = Lang.TR,
            assetName = "suggestion_words_tr.txt",
            sourceName = "turkish_suggestions_expanded.txt",
            expectedSourceCount = 420_318,
            expectedExcludedCount = 4,
            expectedIdentityDuplicates = 0,
            expectedAssetCount = 420_314,
        )
        assertAssetMatchesSource(
            root = root,
            language = Lang.ID,
            assetName = "suggestion_words_id.txt",
            sourceName = "indonesian_suggestions_expanded.txt",
            expectedSourceCount = 81_031,
            expectedExcludedCount = 4,
            expectedIdentityDuplicates = 3,
            expectedAssetCount = 81_024,
        )
    }

    @Test
    fun bundledAndInstalledLanguageWordsMergeInOrderWithoutDuplicateIdentities() {
        val turkish = mergeLanguageSuggestionWords(
            language = Lang.TR,
            bundledWords = listOf("İzmir", "ışık"),
            installedWords = listOf("izmir", "Ankara", "invalid word"),
        )
        assertEquals(listOf("izmir", "Ankara", "ışık"), turkish)

        val indonesian = mergeLanguageSuggestionWords(
            language = Lang.ID,
            bundledWords = listOf("buku-buku", "bahasa"),
            installedWords = listOf("Buku-buku", "makan"),
        )
        assertEquals(listOf("Buku-buku", "makan", "bahasa"), indonesian)
    }

    @Test
    fun expandedAssetsFeedTheSamePrefixSuggestionEngineAsInstalledPacks() {
        val root = findRepositoryRoot()
        val turkishWords = File(root, "app/src/main/assets/suggestion_words_tr.txt")
            .readLines(Charsets.UTF_8)
        val indonesianWords = File(root, "app/src/main/assets/suggestion_words_id.txt")
            .readLines(Charsets.UTF_8)
        val engine = SuggestionEngine.defaultForTests(
            turkishWords = turkishWords,
            indonesianWords = indonesianWords,
        )

        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.TR))
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ID))
        assertContainsIdentity(
            expected = turkishWords.first(),
            actual = engine.suggest("v", "", enabled = false, language = Lang.TR, maxSuggestions = 7),
            language = Lang.TR,
        )
        assertContainsIdentity(
            expected = indonesianWords.first(),
            actual = engine.suggest("y", "", enabled = false, language = Lang.ID, maxSuggestions = 7),
            language = Lang.ID,
        )

        listOf("m", "me", "mer").forEach { prefix ->
            val candidates = engine.suggest(prefix, "", enabled = false, language = Lang.TR, maxSuggestions = 7)
            assertTrue("Turkish '$prefix' should return several candidates: $candidates", candidates.size >= 4)
            assertTrue(candidates.all { normalizeSuggestionText(it, Lang.TR).startsWith(normalizeSuggestionText(prefix, Lang.TR)) })
        }
        listOf("m", "ma").forEach { prefix ->
            val candidates = engine.suggest(prefix, "", enabled = false, language = Lang.ID, maxSuggestions = 7)
            assertTrue("Indonesian '$prefix' should return several candidates: $candidates", candidates.size >= 4)
            assertTrue(candidates.all { normalizeSuggestionText(it, Lang.ID).startsWith(normalizeSuggestionText(prefix, Lang.ID)) })
        }
    }

    private fun assertAssetMatchesSource(
        root: File,
        language: Lang,
        assetName: String,
        sourceName: String,
        expectedSourceCount: Int,
        expectedExcludedCount: Int,
        expectedIdentityDuplicates: Int,
        expectedAssetCount: Int,
    ) {
        val assetFile = File(root, "app/src/main/assets/$assetName")
        val asset = assetFile.readLines(Charsets.UTF_8)
        val source = File(root, "tools/data/$sourceName").readLines(Charsets.UTF_8)
        val eligibleSource = source.filterNot(SharedSuggestionPolicy::containsBlockedWord)
        val uniqueSource = eligibleSource.distinctBy { suggestionIdentityKey(it, language) }
        val identities = asset.map { suggestionIdentityKey(it, language) }

        assertEquals(expectedSourceCount, source.size)
        assertEquals(expectedExcludedCount, source.size - eligibleSource.size)
        assertEquals(expectedIdentityDuplicates, eligibleSource.size - uniqueSource.size)
        assertEquals(expectedAssetCount, asset.size)
        assertEquals(uniqueSource, asset)
        assertEquals(expectedAssetCount, identities.toSet().size)
        assertTrue(asset.all { isLearnableSuggestionWord(it, language) })
        assertTrue(asset.none(SharedSuggestionPolicy::containsBlockedWord))
        assertTrue(assetFile.readBytes().endsWithNewline())
    }

    private fun assertContainsIdentity(expected: String, actual: List<String>, language: Lang) {
        val identities = actual.map { suggestionIdentityKey(it, language) }
        assertTrue("Missing ${language.id} suggestion for the asset's first prefix", suggestionIdentityKey(expected, language) in identities)
        assertEquals(identities.size, identities.toSet().size)
    }

    private fun findRepositoryRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.canonicalFile }
        return candidates.firstOrNull {
            File(it, "app/src/main/assets/suggestion_words_tr.txt").isFile
        } ?: error("Could not locate repository root from ${File(".").canonicalPath}")
    }

    private fun ByteArray.endsWithNewline(): Boolean = lastOrNull() == '\n'.code.toByte()
}
