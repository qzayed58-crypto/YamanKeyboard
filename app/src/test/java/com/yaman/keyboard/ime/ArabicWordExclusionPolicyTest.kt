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

    @Test fun ArabicMarksAreIgnoredAndOnlyTheTaMarbutaHehVariantIsDerived() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("كَلِمَة"))

        assertTrue(policy.isBlockedWord("كلمة"))
        assertTrue(policy.isBlockedWord("كَلِمَة"))
        assertTrue(policy.isBlockedWord("كلمه"))
        assertFalse(policy.isBlockedWord("كلمات"))
        assertFalse(policy.isBlockedWord("مكلمة"))
    }

    @Test fun onlyWholeTokensAreMatched() {
        val policy = ArabicWordExclusionPolicy.fromEntries(listOf("fixture"))

        assertTrue(policy.containsBlockedWord("before fixture after"))
        assertFalse(policy.containsBlockedWord("prefixture"))
        assertFalse(policy.containsBlockedWord("fixtures"))
    }

    @Test fun substringFragmentsMatchWithinOneCompleteTokenOnly() {
        val policy = ArabicWordExclusionPolicy.fromEntries(emptyList(), listOf("xyz"))
        assertTrue(policy.isBlockedWord("prefixxyzsuffix"))
        assertTrue(policy.containsBlockedWord("before prefixxyzsuffix after"))
        assertFalse(policy.containsBlockedWord("before prefix x y z suffix"))
        assertEquals("before   after", policy.removeBlockedWords("before prefixxyzsuffix after"))
        assertEquals(listOf("safe", "other"), policy.filterSuggestions(listOf("safe", "prefixxyzsuffix", "other")))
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

    @Test fun learnedHistoryRejectsAndPrunesWordsContainingFragments() {
        val policy = ArabicWordExclusionPolicy.fromEntries(emptyList(), listOf("xyz"))
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            words = linkedMapOf("prefixxyzsuffix" to 2, "safe" to 1),
            nextWords = linkedMapOf(
                "prefixxyzsuffix" to linkedMapOf("prefixxyzsuffix" to 1, "safe" to 1),
                "hello" to linkedMapOf("prefixxyzsuffix" to 1, "world" to 2),
            ),
            recentNextWords = linkedMapOf(
                "prefixxyzsuffix" to mutableListOf("safe"),
                "hello" to mutableListOf("prefixxyzsuffix", "world"),
            ),
            wordExclusionPolicy = { policy },
        )

        assertFalse(learning.remember("prefixxyzsuffix", "hello"))
        assertTrue(learning.remember("clear", "hello prefixxyzsuffix"))
        assertTrue(learning.pruneBlockedEntries())
        assertTrue(learning.words.keys.none(policy::isBlockedWord))
        assertTrue(learning.nextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.nextWords.values.all { followers -> followers.keys.none(policy::isBlockedWord) })
        assertTrue(learning.recentNextWords.keys.none(policy::containsBlockedWord))
        assertTrue(learning.recentNextWords.values.flatten().none(policy::isBlockedWord))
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
