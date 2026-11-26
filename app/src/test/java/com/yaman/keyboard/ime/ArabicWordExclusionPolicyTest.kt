package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicWordExclusionPolicyTest {
    @Test fun finalTaMarbutaVariantAndInternalEntrySpacesAreNormalized() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixt ureةً"))

        assertTrue(policy.isBlockedWord("fixtureة"))
        assertTrue(policy.isBlockedWord("fixtureه"))
    }

    @Test fun onlyWholeTokensAreMatched() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixture"))

        assertTrue(policy.containsBlockedWord("before fixture after"))
        assertFalse(policy.containsBlockedWord("prefixture"))
        assertFalse(policy.containsBlockedWord("fixtures"))
    }

    @Test fun blockedTokensAreRemovedFromContextAndSuggestionResults() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixture"))

        assertEquals("before   after", policy.removeBlockedWords("before fixture after"))
        assertEquals(listOf("safe", "prefixture"), policy.filterSuggestions(listOf("safe", "fixture", "prefixture")))
    }

    @Test fun localLearningRejectsBlockedWordsAndScrubsBlockedContext() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixture"))
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            wordExclusionPolicy = { policy },
        )

        assertFalse(learning.remember("fixture", "hello"))
        assertTrue(learning.remember("safe", "hello fixture"))
        assertFalse(learning.nextWords.keys.any(policy::containsBlockedWord))
        assertFalse(learning.recentNextWords.keys.any(policy::containsBlockedWord))
    }

    @Test fun previouslyStoredBlockedWordsAndContextsCanBePruned() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixture"))
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            words = linkedMapOf("fixture" to 2, "safe" to 1),
            nextWords = linkedMapOf("fixture" to linkedMapOf("safe" to 1), "hello" to linkedMapOf("fixture" to 1, "world" to 2)),
            recentNextWords = linkedMapOf("fixture" to mutableListOf("safe"), "hello" to mutableListOf("fixture", "world")),
            wordExclusionPolicy = { policy },
        )

        assertTrue(learning.pruneBlockedEntries())
        assertEquals(mapOf("safe" to 1), learning.words)
        assertEquals(mapOf("hello" to linkedMapOf("world" to 2)), learning.nextWords)
        assertEquals(mapOf("hello" to mutableListOf("world")), learning.recentNextWords)
    }
}
