package com.yaman.keyboard.ime

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArabicPrefixRuleSuggestionTest {
    private val words = listOf("كف", "كيف", "كتاب", "كتابة", "كتابي", "كريه", "من", "منذ", "منزل")

    @Before fun enable() { SuggestionEngine.arabicPrefixRuleEnabled = true }
    @After fun disable() { SuggestionEngine.arabicPrefixRuleEnabled = false }

    private fun engine() = SuggestionEngine.defaultForTests(arabicWords = words)

    @Test fun oneLetterShowsOnlyTwoLetterWords() {
        val result = engine().suggest(prefix = "ك", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كف"))
        assertFalse(result.contains("كتاب"))
        assertFalse(result.contains("كيف"))
    }

    @Test fun twoLettersReachFourLetterWords() {
        val result = engine().suggest(prefix = "كت", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كتاب"))
        assertFalse(result.contains("كتابة"))
    }

    @Test fun usedWordBypassesTheRule() {
        val result = engine().suggest(
            prefix = "ك", beforeWord = "", enabled = true, language = Lang.AR,
            learnedRecentWords = listOf("كيف"), maxSuggestions = 7,
        )
        assertEquals("كيف", result.first())
    }

    @Test fun ruleOffKeepsOldBehaviour() {
        SuggestionEngine.arabicPrefixRuleEnabled = false
        val result = engine().suggest(prefix = "ك", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كتاب"))
    }
}
