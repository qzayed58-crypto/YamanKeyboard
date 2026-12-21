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

    @Test fun oneLetterReachesFourLetterWordsAtTwentyFivePercent() {
        val result = engine().suggest(prefix = "ك", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كف"))
        // كيف: ك is one of three letters (33%), so it is suggested.
        assertTrue(result.contains("كيف"))
        // كتاب: ك is one of four letters (exactly 25%), so it is suggested.
        assertTrue(result.contains("كتاب"))
        // كتابي: ك is one of five letters (20%), so it is not yet.
        assertFalse(result.contains("كتابي"))
    }

    @Test fun twoLettersReachLongerWords() {
        val result = engine().suggest(prefix = "كت", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كتاب"))
        assertTrue(result.contains("كتابة"))
    }

    @Test fun usedWordBypassesTheRule() {
        val result = engine().suggest(
            prefix = "ك", beforeWord = "", enabled = true, language = Lang.AR,
            learnedRecentWords = listOf("كتابي"), maxSuggestions = 7,
        )
        assertEquals("كتابي", result.first())
    }

    @Test fun ruleOffKeepsOldBehaviour() {
        SuggestionEngine.arabicPrefixRuleEnabled = false
        val result = engine().suggest(prefix = "ك", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("كتاب"))
    }
}
