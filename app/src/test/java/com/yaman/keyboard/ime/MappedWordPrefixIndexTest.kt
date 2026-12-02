package com.yaman.keyboard.ime

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MappedWordPrefixIndexTest {
    private data class IndexCase(
        val language: Lang,
        val assetPath: String,
        val prefix: String,
        val expectedCount: Int,
    )

    @Test
    fun bundledTurkishIndonesianAndKoreanIndexesReturnRealPrefixMatches() {
        val cases = listOf(
            IndexCase(Lang.TR, "language_packs/turkish/suggestions.bin", "mer", 420_314),
            IndexCase(Lang.ID, "language_packs/indonesian/suggestions.bin", "kam", 81_024),
            IndexCase(Lang.KO, "language_packs/korean/suggestions.bin", "안녕", 79_358),
        )

        cases.forEach { (language, assetPath, prefix, expectedCount) ->
            val bytes = bundledAsset(assetPath).readBytes()
            val index = MappedWordPrefixIndex.openForTest(ByteBuffer.wrap(bytes), language)
            assertEquals(expectedCount, index.size)
            val suggestions = index.candidatesForPrefix(prefix).take(7).toList()
            assertTrue("Expected one to seven matches for $language", suggestions.isNotEmpty() && suggestions.size <= 7)
            assertTrue("Expected real $language dictionary suggestions", suggestions.isNotEmpty())
            assertTrue(suggestions.all {
                suggestionIdentityKey(it, language).startsWith(normalizeSuggestionText(prefix, language))
            })
            assertTrue(index.candidatesForPrefix("zzq-not-a-real-prefix").none())

            val engine = SuggestionEngine.defaultForTests(
                turkishMappedIndex = index.takeIf { language == Lang.TR },
                indonesianMappedIndex = index.takeIf { language == Lang.ID },
                koreanMappedIndex = index.takeIf { language == Lang.KO },
            )
            assertTrue(engine.hasOptionalLanguageSuggestions(language))
            val engineSuggestions = engine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7)
            assertTrue("SuggestionEngine must return one to seven bundled matches for $language", engineSuggestions.isNotEmpty() && engineSuggestions.size <= 7)
            assertTrue(engineSuggestions.all { isSuggestionLanguageText(it, language) })
            assertTrue(engineSuggestions.all {
                suggestionIdentityKey(it, language).startsWith(normalizeSuggestionText(prefix, language))
            })
        }
    }

    private fun bundledAsset(relativePath: String): File {
        val candidates = listOf(
            File("src/main/assets/$relativePath"),
            File("app/src/main/assets/$relativePath"),
        )
        return candidates.firstOrNull(File::isFile)
            ?: error("Bundled index asset is missing")
    }
}
