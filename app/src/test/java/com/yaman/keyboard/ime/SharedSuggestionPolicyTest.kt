package com.yaman.keyboard.ime

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SharedSuggestionPolicyTest {
    private lateinit var previousPolicy: ArabicWordExclusionPolicy

    @Before
    fun installTestPolicy() {
        previousPolicy = ArabicWordExclusionPolicyProvider.current()
        ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.fromEntries(listOf("fixtureة", "scenario")))
    }

    @After
    fun restorePolicy() {
        ArabicWordExclusionPolicyProvider.setForTests(previousPolicy)
    }

    @Test
    fun localExclusionsAreFilteredFromSharedSuggestionCandidates() {
        assertTrue(SharedSuggestionPolicy.containsBlockedWord("fixtureة"))
        assertTrue(SharedSuggestionPolicy.containsBlockedWord("fixtureه"))
        assertFalse(SharedSuggestionPolicy.containsBlockedWord("fixture"))
        assertEquals(listOf("safe"), SharedSuggestionPolicy.filterSuggestions(listOf("fixtureة", "safe")))
    }

    @Test
    fun excludedEntryCannotReturnFromDictionaryPersonalOrContextualSources() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("scenario", "safe", "friendly", "fun"),
            englishNextWords = mapOf("hello" to listOf("scenario", "fun")),
        )

        val candidates = engine.suggest(
            prefix = "f",
            beforeWord = "hello",
            learned = mapOf("scenario" to 50),
            learnedNextWords = mapOf("hello" to mapOf("scenario" to 30, "fun" to 5)),
            learnedRecentNextWords = mapOf("hello" to listOf("scenario", "fun")),
            maxSuggestions = 7,
        )

        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.none(SharedSuggestionPolicy::containsBlockedWord))
    }

    @Test
    fun completedExcludedTokenKeepsOnlyItsFirstLetterAndMasksTheRest() {
        val mask = SharedSuggestionPolicy.completedWordMaskAtEnd("fixtureة")

        assertEquals("fixtureة", mask?.original)
        assertEquals("f*******", mask?.replacement)
        assertEquals("f*******", SharedSuggestionPolicy.maskText("fixtureة"))
    }
}
