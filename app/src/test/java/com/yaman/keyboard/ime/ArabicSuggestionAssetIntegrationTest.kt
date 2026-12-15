package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class ArabicSuggestionAssetIntegrationTest {
    @Test
    fun expandedArabicFormsAreUniqueCompleteAndEligibleForTheEngine() {
        val root = findRepositoryRoot()
        val assetWords = File(root, "app/src/main/assets/suggestion_words_ar.txt")
            .readLines(Charsets.UTF_8)
        val sourceWords = GZIPInputStream(
            File(root, "tools/data/arabic_suggestions_expanded.txt.gz").inputStream(),
        ).bufferedReader(Charsets.UTF_8).useLines { it.toList() }

        assertEquals(18_758, sourceWords.size)
        assertEquals(sourceWords.size, sourceWords.toSet().size)
        assertEquals(16281, assetWords.size - sourceWords.size)
        assertEquals(35039, assetWords.size)
        assertEquals(assetWords.size, assetWords.toSet().size)
        assertEquals(sourceWords, assetWords.takeLast(sourceWords.size))

        val oldIdentityKeys = assetWords.take(16281)
            .map { suggestionIdentityKey(it, Lang.AR) }
            .toSet()
        val newIdentityKeys = sourceWords.map { suggestionIdentityKey(it, Lang.AR) }
        assertEquals(sourceWords.size, newIdentityKeys.toSet().size)
        assertTrue("New forms must not collide with existing Arabic suggestions", newIdentityKeys.toSet().intersect(oldIdentityKeys).isEmpty())
        assertTrue(
            "Every new form must pass the engine's language, word-shape, and shared blocklist checks",
            sourceWords.all { isLearnableSuggestionWord(it, Lang.AR) && !SharedSuggestionPolicy.containsBlockedWord(it) },
        )
    }

    @Test
    fun dialectAndDictionaryWordsShareOneDeduplicatedSuggestionRow() {
        val dialect = ArabicDialectSuggestions.fromText(
            """
                1. اللهجة السعودية (اختبار)
                وش السالفة يا رجال
            """.trimIndent(),
        )
        val engine = SuggestionEngine.defaultForTests(
            dialectSuggestions = dialect,
            arabicWords = listOf("وش", "وطن", "وردة"),
        )

        val result = engine.suggest(
            prefix = "و",
            beforeWord = "",
            enabled = false,
            language = Lang.AR,
            maxSuggestions = 7,
        )

        assertEquals(listOf("وش", "وطن", "وردة"), result)
        val identities = result.map { suggestionIdentityKey(it, Lang.AR) }
        assertEquals(identities.size, identities.toSet().size)
    }

    @Test
    fun prebuiltPoolIsOneDeduplicatedListStartingWithTheMainDictionary() {
        val root = findRepositoryRoot()
        val pool = File(root, "app/src/main/assets/suggestion_words_ar_pool.txt")
            .readLines(Charsets.UTF_8)
        val main = File(root, "app/src/main/assets/suggestion_words_ar.txt")
            .readLines(Charsets.UTF_8)

        // One place: main dictionary first (identity-deduped), then the merged
        // corpus/dialect/novel words; no identity duplicates anywhere.
        val poolIdentities = pool.map { suggestionIdentityKey(it, Lang.AR) }
        assertEquals(pool.size, poolIdentities.toSet().size)
        assertTrue(pool.size > main.size)
        val mainIdentities = main.map { suggestionIdentityKey(it, Lang.AR) }.distinct()
        assertEquals(mainIdentities, poolIdentities.take(mainIdentities.size))
        assertTrue(pool.all { isLearnableSuggestionWord(it, Lang.AR) })
    }

    private fun findRepositoryRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.canonicalFile }
        return candidates.firstOrNull {
            File(it, "app/src/main/assets/suggestion_words_ar.txt").isFile
        } ?: error("Could not find repository root from ${File(".").canonicalPath}")
    }
}
