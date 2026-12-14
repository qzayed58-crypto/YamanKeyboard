package com.yaman.keyboard.ime

import com.yaman.keyboard.sync.SyncPayloadPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicWordExclusionPolicyTest {
    @Test
    fun requestedArabicWordsAndMaskedFormsAreExcludedWithOnlySpecifiedSpellingFolds() {
        val requested = listOf(
            "نيك", "نيكني", "سكس", "إباحية", "أجلخ", "اجلخ",
            "زغب", "أزغب", "ازغب", "مزغوب", "مزغوبة",
        )
        val policy = ArabicWordExclusionPolicy.fromEntries(requested)
        val alefVariants = listOf('ا', 'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ', 'ٵ')
            .flatMap { alef -> listOf("${alef}باحية", "${alef}باحيه") }
        val ajlakhVariants = listOf('ا', 'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ', 'ٵ')
            .map { alef -> "${alef}جلخ" }

        alefVariants.forEach { spelling -> assertTrue("Expected spelling to be blocked: $spelling", policy.isBlockedWord(spelling)) }
        ajlakhVariants.forEach { spelling ->
            assertTrue("Expected alef spelling to be blocked: $spelling", policy.isBlockedWord(spelling))
            assertTrue("Expected masked alef spelling to be blocked: $spelling", policy.isBlockedWord("${spelling.dropLast(2)}**"))
        }
        listOf("إِبَاحِيَّة", "اباحيه", "أ***ية", "ا***يه", "ن**", "نيك**", "س**", "أج**", "اج**", "ز**", "أز**", "از**", "مزغ**", "مزغو**")
            .forEach { spelling -> assertTrue("Expected original or masked form to be blocked: $spelling", policy.isBlockedWord(spelling)) }

        assertFalse("A different root must remain allowed", policy.isBlockedWord("رغبة"))
        assertFalse("An unrelated word must remain allowed", policy.isBlockedWord("مباح"))
        assertFalse("Alef folding must not expand pre-existing non-requested entries", ArabicWordExclusionPolicy.fromEntries(listOf("أمان")).isBlockedWord("امان"))
        assertEquals(
            listOf("آمن", "رغبة"),
            policy.filterSuggestions(
                listOf("نيك", "ن**", "نيكني", "نيك**", "سكس", "س**", "إباحية", "إ***ية", "أجلخ", "أج**", "اجلخ", "اج**", "زغب", "ز**", "أزغب", "أز**", "ازغب", "از**", "مزغوب", "مزغ**", "مزغوبة", "مزغو**", "آمن", "رغبة"),
            ),
        )
    }

    @Test
    fun zaghbRootBlocksHamzaAndPronounSuffixFormsAndMasksTheLastTwoLetters() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("زغب"))
        val related = listOf("أزغبني", "ازغبني", "أزغبك", "ازغبك", "مُزْغُوبَة")

        related.forEach { word -> assertTrue("Expected zaghb-root form to be blocked: $word", policy.isBlockedWord(word)) }
        assertEquals("أزغب**", policy.maskCompletedWordAfterSpace("أزغبني", spacePressed = true)?.replacement)
        assertEquals("ازغ**", policy.maskCompletedWordAfterSpace("ازغبك", spacePressed = true)?.replacement)
        assertTrue(policy.isBlockedWord("أزغب**"))
        assertTrue(policy.isBlockedWord("ازغ**"))
        assertEquals(listOf("صديق", "رغبة"), policy.filterSuggestions(listOf("أزغبني", "ازغبك", "أزغب**", "ازغ**", "صديق", "رغبة")))
        assertFalse(policy.isBlockedWord("رغبة"))
    }

    @Test
    fun requestedWordsUseTheirSpecifiedLastTwoOrThreeMiddleLetterMasks() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("نيك", "سكس", "نيكني", "إباحية", "اجلخ", "زغب"))

        assertEquals("ن**", policy.maskCompletedWordAfterSpace("نيك", spacePressed = true)?.replacement)
        assertEquals("س**", policy.maskCompletedWordAfterSpace("سكس", spacePressed = true)?.replacement)
        assertEquals("نيك**", policy.maskCompletedWordAfterSpace("نيكني", spacePressed = true)?.replacement)
        assertEquals("إ***ية", policy.maskCompletedWordAfterSpace("إباحية", spacePressed = true)?.replacement)
        assertEquals("ا***يه", policy.maskCompletedWordAfterSpace("اباحيه", spacePressed = true)?.replacement)
        assertEquals("اج**", policy.maskCompletedWordAfterSpace("اجلخ", spacePressed = true)?.replacement)
        assertEquals("ز**", policy.maskCompletedWordAfterSpace("زغب", spacePressed = true)?.replacement)
    }

    @Test
    fun matchingIsCompleteTokenOnlyAndIgnoresArabicDiacritics() {
            val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx", "ثجخة"))

        assertTrue(policy.isBlockedWord("qzx"))
        assertTrue(policy.isBlockedWord("ثَجْخَة"))
        assertFalse(policy.isBlockedWord("aqzxw"))
        assertFalse(policy.containsBlockedWord("aqzxw"))
        assertFalse(policy.containsBlockedWord("منيرة"))
        assertEquals(listOf("aqzxw", "منيرة"), policy.filterSuggestions(listOf("qzx", "aqzxw", "منيرة")))
    }

    @Test
    fun finalHehVariantMustBeExplicitlyPresent() {
        val baseOnly = ArabicWordExclusionPolicy.fromEntries(listOf("ثجخة"))
        assertTrue(baseOnly.isBlockedWord("ثجخة"))
        assertFalse(baseOnly.isBlockedWord("ثجخه"))

        val withExplicitVariant = ArabicWordExclusionPolicy.fromEntries(listOf("ثجخة", "ثجخه"))
        assertTrue(withExplicitVariant.isBlockedWord("ثجخه"))
        assertEquals("ث**ه", withExplicitVariant.maskCompletedWordAfterSpace("ثجخه", spacePressed = true)?.replacement)
    }

    @Test
    fun maskRequiresSpaceAndUsesThreeLetterOrLongerMiddlePattern() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx", "qzxw", "qzxwa"))

        assertNull(policy.maskCompletedWordAfterSpace("qzx", spacePressed = false))
        assertEquals("q*x", policy.maskCompletedWordAfterSpace("qzx", spacePressed = true)?.replacement)
        assertEquals("q**w", policy.maskCompletedWordAfterSpace("qzxw", spacePressed = true)?.replacement)
        assertEquals("q**wa", policy.maskCompletedWordAfterSpace("qzxwa", spacePressed = true)?.replacement)
        val shortPolicy = ArabicWordExclusionPolicy.fromEntries(listOf("qx"))
        assertEquals("**", shortPolicy.maskCompletedWordAfterSpace("qx", spacePressed = true)?.replacement)
    }

    @Test
    fun maskingKeepsDiacriticsAttachedToRetainedGraphemes() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("ثجخ"))
        val mask = policy.maskCompletedWordAfterSpace("ث\u064Eج\u0650خ\u064F", spacePressed = true)

        assertEquals("ث\u064E*خ\u064F", mask?.replacement)
    }

    @Test
    fun partialTypingAndNonSpaceActionsDoNotProduceAMask() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx"))

        assertNull(policy.maskCompletedWordAfterSpace("qz", spacePressed = false))
        assertNull(policy.maskCompletedWordAfterSpace("qz", spacePressed = true))
        assertNull(policy.maskCompletedWordAfterSpace("qzx", spacePressed = false))
        assertEquals("q*x", policy.maskCompletedWordAfterSpace("qzx", spacePressed = true)?.replacement)
    }

    @Test
    fun localLearningDoesNotStoreBlockedTokensOrContexts() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx"))
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            wordExclusionPolicy = { policy },
        )

        assertFalse(learning.remember("qzx", "safe context"))
        assertTrue(learning.words.isEmpty())
        assertTrue(learning.remember("hello", "qzx"))
        assertTrue(learning.nextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.nextWords.values.flatMap { it.keys }.none(policy::isBlockedWord))
    }

    @Test
    fun requestedArabicWordsAndMasksAreNeverLearnedOrKeptInContexts() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("نيك", "سكس", "إباحية", "اجلخ", "زغب"))
        val learning = LocalSuggestionLearningData(
            language = Lang.AR,
            wordExclusionPolicy = { policy },
        )

        assertFalse(learning.remember("نيك", "آمن"))
        assertTrue(learning.remember("آمن", "نيك س** إ***ية"))
        assertTrue(learning.remember("آمن", "سيء وجيد"))
        assertTrue(learning.words.keys.none(policy::isBlockedWord))
        assertTrue(learning.nextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.nextWords.values.flatMap { it.keys }.none(policy::isBlockedWord))
        assertTrue(learning.recentNextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.recentNextWords.values.flatten().none(policy::isBlockedWord))
    }

    @Test
    fun oldLearningStructuresArePrunedBeforeReuseOrSync() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx"))
        val words = linkedMapOf("qzx" to 1, "hello" to 2)
        val transitions = linkedMapOf(
            "safe" to linkedMapOf("qzx" to 1, "hello" to 2),
            "qzx" to linkedMapOf("hello" to 1),
        )
        val recent = linkedMapOf(
            "safe" to mutableListOf("qzx", "hello"),
            "qzx" to mutableListOf("hello"),
        )
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            words = words,
            nextWords = transitions,
            recentNextWords = recent,
            wordExclusionPolicy = { policy },
        )

        assertTrue(learning.pruneBlockedEntries())
        assertFalse(learning.words.containsKey("qzx"))
        assertTrue(learning.nextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.nextWords.values.flatMap { it.keys }.none(policy::isBlockedWord))
        assertTrue(learning.recentNextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.recentNextWords.values.flatten().none(policy::isBlockedWord))
    }

    @Test
    fun syncPayloadSanitizationRemovesExactBlockedLearningEntries() {
        val previous = ArabicWordExclusionPolicyProvider.current()
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("qzx"))
        ArabicWordExclusionPolicyProvider.setForTests(policy)
        try {
            val payload = JSONObject().put(
                "learned_words_en",
                JSONObject().put("qzx", 1).put("hello", 2).toString(),
            )
            val safe = SyncPayloadPolicy.sanitize(payload)
            val words = JSONObject(safe.getString("learned_words_en"))

            assertFalse(words.has("qzx"))
            assertTrue(words.has("hello"))
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(previous)
        }
    }

    @Test
    fun neutralWordIsNotMaskedBySubstringMatching() {
        val previous = ArabicWordExclusionPolicyProvider.current()
        ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.fromEntries(listOf("qzx")))
        try {
            assertFalse(SharedSuggestionPolicy.containsBlockedWord("منيرة"))
            assertEquals("منيرة", SharedSuggestionPolicy.maskText("منيرة"))
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(previous)
        }
    }
}
