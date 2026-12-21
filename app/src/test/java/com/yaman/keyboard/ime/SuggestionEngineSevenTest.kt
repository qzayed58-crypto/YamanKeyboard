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

    @Test fun sevenSuggestionModePrioritizesDirectContextThenPersonalPrefixThenDictionaryFill() {
        val testEngine = SuggestionEngine.defaultForTests(
            englishWords = listOf("the", "thank", "thing", "this", "tall"),
            englishNextWords = mapOf("how" to listOf("to", "together")),
        )
        val result = testEngine.suggest(
            prefix = "t",
            beforeWord = "how ",
            enabled = true,
            language = Lang.EN,
            learnedRecentNextWords = mapOf("how" to listOf("there", "today")),
            learnedRecentWords = listOf("theremin", "theme"),
            maxSuggestions = 7,
        )

        assertEquals(7, result.size)
        assertEquals(listOf("there", "today", "to", "together"), result.take(4))
        assertEquals(listOf("theremin", "theme"), result.drop(4).take(2))
        assertEquals(listOf("the"), result.drop(6))
    }

    @Test fun emptyPrefixAfterCompletedWordKeepsDirectFirstThenUsesDictionaryIncludingWithNoDirectWord() {
        val words = listOf("how", "the", "did", "today", "there", "thanks", "thing", "think")
        val withDirect = SuggestionEngine.defaultForTests(
            englishWords = words,
            englishNextWords = mapOf("how" to listOf("did")),
        )
        val directThenDictionary = withDirect.suggest(
            prefix = "",
            beforeWord = "how ",
            enabled = false,
            language = Lang.EN,
            maxSuggestions = 7,
        )
        val withoutDirect = SuggestionEngine.defaultForTests(
            englishWords = words,
            englishNextWords = emptyMap(),
        ).suggest(
            prefix = "",
            beforeWord = "how ",
            enabled = false,
            language = Lang.EN,
            maxSuggestions = 7,
        )

        assertEquals(listOf("did", "the", "today", "there", "thanks", "thing", "think"), directThenDictionary)
        assertEquals(listOf("the", "did", "today", "there", "thanks", "thing", "think"), withoutDirect)
    }

    @Test fun normalEnglishModeReturnsFourCandidates() {
        val result = engine.suggest(prefix = "t", beforeWord = "", language = Lang.EN)
        assertEquals(4, result.size)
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
        // Bundled English next-words are gone: English is the morphology
        // words only, so no bundled continuation follows the previous word;
        // the seven are the morphology plain words. Words already typed in
        // the sentence (the, we, are...) are not re-suggested as dictionary
        // fill, so the leads and thanks takes the seventh slot.
        val context = "we are planning to visit the new museum this weekend"
        val result = engine.suggest(
            prefix = "",
            beforeWord = "$context ",
            language = Lang.EN,
            maxSuggestions = 7,
        )
        assertEquals(listOf("a", "an", "hello", "hi", "goodbye", "bye", "thanks"), result)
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
