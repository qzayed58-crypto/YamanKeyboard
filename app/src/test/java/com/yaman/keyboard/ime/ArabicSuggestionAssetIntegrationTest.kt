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
        // Base is unchanged; 14 source-tail forms were deleted by the user.
        assertEquals(16272, assetWords.size - sourceWords.size + 14)
        assertEquals(35016, assetWords.size)
        assertEquals(assetWords.size, assetWords.toSet().size)
        // The source words stay in order in the asset, except exactly these
        // user-decided spelling corrections (2026-12-16 و review):
        // tanween/hamza fixes and والعالمين for the nonexistent وٱلعملين.
        // Checked as an order-preserving subsequence, not positionally:
        // deletions/additions elsewhere shift the base/tail boundary, so a
        // positional zip would misalign and report thousands of false diffs.
        // Any other missing or reordered source word fails.
        val substitutions = mapOf(
            "وأيضا" to "وأيضاً",
            "واحدا" to "واحد",
            "وخصوصا" to "وخصوصاً",
            "واعدة" to "وأعده",
            "وحاليا" to "وحالياً",
            "واب" to "وأب",
            "وفعلا" to "وفعلاً",
            "وٱلعملين" to "والعالمين",
        )
        assertTrue(
            "Every documented substitution must come from the source",
            substitutions.keys.all { it in sourceWords },
        )
        assertTrue(
            "Substituted originals must be gone and replacements present",
            substitutions.all { (original, replacement) ->
                original !in assetWords && replacement in assetWords
            },
        )
        // User-ordered deletions (2026-12-16 و review): these source forms
        // were removed from the asset entirely; وبأليوم was corrected to
        // باليوم, which already existed, so it collapsed away.
        val deletions = setOf(
            "وات", "واعف", "وآكده", "وأنهما", "واس",
            "وبٱليوم", "وج", "ونال", "وول",
            // Later 2026-12-16 review: ألف الإطلاق forms, names the user
            // does not know, and ورزازات corrected to وزارات (already
            // present, so it collapsed away).
            "وذروا", "وضوحا", "واضحا", "وثقت", "وحيدا", "وضعا",
            "واقعيا", "واقفا", "وانغ", "واتسون", "ويليام",
            "وبوركينا", "وجوليان", "ورزازات",
        )
        assertTrue("Empty entry must not be in the asset", "" !in assetWords)
        assertTrue(
            "Every documented deletion must come from the source",
            deletions.all { it in sourceWords },
        )
        assertTrue(
            "Deleted forms must be absent from the asset",
            deletions.none { it in assetWords },
        )
        assertTrue("باليوم (correction of وبأليوم) must be present", "باليوم" in assetWords)
        val mappedSourceWords = sourceWords
            .filter { it.isNotEmpty() && it !in deletions }
            .map { substitutions[it] ?: it }
        val assetPositions = assetWords.withIndex().associate { it.value to it.index }
        var lastPosition = -1
        val missingSourceWords = mutableListOf<String>()
        for (word in mappedSourceWords) {
            val position = assetPositions[word]
            if (position == null || position <= lastPosition) {
                missingSourceWords += word
            } else {
                lastPosition = position
            }
        }
        assertEquals(
            "Source words (with the 8 documented substitutions, minus the " +
                "documented deletions and the empty entry) must appear " +
                "in the asset in order; missing/reordered: $missingSourceWords",
            emptyList<String>(),
            missingSourceWords,
        )

        val oldWordsByIdentity = assetWords.take(16272)
            .groupBy { suggestionIdentityKey(it, Lang.AR) }
        val newIdentityKeys = sourceWords.map { suggestionIdentityKey(it, Lang.AR) }
        assertEquals(sourceWords.size, newIdentityKeys.toSet().size)
        val identityCollisions = mappedSourceWords.flatMap { word ->
            oldWordsByIdentity[suggestionIdentityKey(word, Lang.AR)].orEmpty().map { existing -> existing to word }
        }.toSet()
        assertEquals(
            setOf("وأبدأ" to "وابدأ", "التاخر" to "التأخر"),
            identityCollisions,
        )
        assertTrue(
            "Every new form must pass the engine's language, word-shape, and shared blocklist checks",
            sourceWords.filter { it.isNotEmpty() }.all { isLearnableSuggestionWord(it, Lang.AR) && !SharedSuggestionPolicy.containsBlockedWord(it) },
        )
    }

    @Test
    fun requestedArabicBlocksAreFilteredWithoutChangingSafeSuggestionOrder() {
        val root = findRepositoryRoot()
        val previous = ArabicWordExclusionPolicyProvider.current()
        val policy = ArabicWordExclusionPolicy.fromEntries(
            File(root, "app/src/main/assets/arabic_word_exclusion.txt").readLines(Charsets.UTF_8),
        )
        ArabicWordExclusionPolicyProvider.setForTests(policy)
        try {
            val blocked = listOf(
                "نيك", "ن**", "نيكني", "نيك**", "سكس", "س**", "إباحية", "اباحيه", "إ***ية", "ا***يه",
                "أجلخ", "اجلخ", "إجلخ", "آجلخ", "ٱجلخ", "ٲجلخ", "ٳجلخ", "ٵجلخ", "أج**", "اج**", "إج**",
                "زغب", "ز**", "أزغب", "ازغب", "أز**", "از**", "مزغوب", "مزغوبة", "مزغ**", "مزغو**",
                "أزغبني", "أزغبك", "ازغبني", "ازغبك", "أزغب**", "أزغ**", "ازغ**",
            )
            val safe = listOf("آمن", "رغبة", "مباح")
            val engine = SuggestionEngine.defaultForTests(
                arabicWords = blocked + safe,
                arabicNextWords = mapOf("^" to blocked + safe),
            )

            val result = engine.suggest("", "", enabled = false, language = Lang.AR, maxSuggestions = 20)

            assertEquals("Only the requested blocked forms should disappear; safe ranks remain ordered", safe, result)
            assertTrue(result.none(policy::containsBlockedWord))
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(previous)
        }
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
