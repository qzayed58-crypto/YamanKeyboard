package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineSevenTest {
    private val engine = SuggestionEngine.defaultForTests()

    @Test fun sevenSuggestionModeCanReturnSevenEnglishCandidates() {
        val result = engine.suggest(prefix = "t", beforeWord = "", language = Lang.EN, maxSuggestions = 7)
        assertEquals(7, result.size)
        assertTrue(result.all { it.startsWith("t", ignoreCase = true) })
    }

    @Test fun normalEnglishModeRemainsThreeCandidates() {
        val result = engine.suggest(prefix = "t", beforeWord = "", language = Lang.EN)
        assertEquals(3, result.size)
    }

    @Test fun sevenSuggestionArabicModeCanReturnSevenCandidates() {
        val result = engine.suggest(prefix = "أ", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(7, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun typingSevenDifferentContinuationsAfterKayfFeedsBothRowsFromOneHistory() {
        val lastSeven = listOf("اليوم", "المدرسة", "العمل", "بخير", "جيد", "البيت", "غدا")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "كيف",
            language = Lang.AR,
            learnedNextWords = mapOf("كيف" to lastSeven.associateWith { 1 }),
            learnedRecentNextWords = mapOf("كيف" to lastSeven),
            personalArabicPhrases = mapOf(lastSeven[2] to 25),
            maxSuggestions = 7,
        )
        val rows = splitSuggestionRows(result)
        assertEquals(lastSeven, result)
        assertEquals(lastSeven.drop(3), rows.compact)
        assertEquals(lastSeven.take(3), rows.expanded)
        assertEquals(lastSeven, rows.expanded + rows.compact)
    }

    @Test fun englishRecentContextAlsoUsesTheSameSevenContinuationHistory() {
        val lastSeven = listOf("doing", "today", "there", "are", "you", "feeling", "fine")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "how",
            language = Lang.EN,
            learnedNextWords = mapOf("how" to lastSeven.associateWith { 1 }),
            learnedRecentNextWords = mapOf("how" to lastSeven),
            maxSuggestions = 7,
        )
        assertEquals(lastSeven, result)
    }

    @Test fun englishBundledSuggestionsUseOnlyTheImmediatelyPreviousWord() {
        val context = "we are planning to visit the new museum this weekend"
        val fullEngine = SuggestionEngine.defaultForTests(
            englishNextWords = mapOf(
                context to listOf("together"),
                "museum this weekend" to listOf("again"),
                "weekend" to listOf("soon"),
            ),
        )
        val result = fullEngine.suggest(
            prefix = "",
            beforeWord = "$context ",
            language = Lang.EN,
            maxSuggestions = 7,
        )
        assertEquals("soon", result.first())
        assertTrue("together" !in result)
        assertTrue("again" !in result)
    }

    @Test fun hiddenRecentCandidateIsNotReintroducedFromFrequencyOrBundledSources() {
        val lastSeven = listOf("اليوم", "المدرسة", "العمل", "بخير", "جيد", "البيت", "غدا")
        val hidden = "العمل"
        val result = engine.suggest(
            prefix = "",
            beforeWord = "كيف",
            language = Lang.AR,
            learnedNextWords = mapOf("كيف" to lastSeven.associateWith { 10 }),
            learnedRecentNextWords = mapOf("كيف" to lastSeven),
            maxSuggestions = 7,
            suppressedCandidates = setOf(hidden),
        )
        assertTrue(hidden !in result)
        assertTrue(result.size >= 4)
    }

    @Test fun persistedDeletionFiltersBundledDefaultSuggestionsWhenTheyLoadAgain() {
        val storedSuppression = SuggestionSuppressionState(setOf("the"))
        val result = engine.suggest(
            prefix = "t",
            beforeWord = "",
            language = Lang.EN,
            maxSuggestions = 7,
            suppressedCandidates = storedSuppression.hiddenCandidates(),
        )
        assertTrue(result.none { it.equals("the", ignoreCase = true) })
    }
}
