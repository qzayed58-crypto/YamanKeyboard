package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionAttemptSuppressionStateTest {
    @Test fun typingSkipsEveryCandidateThatWasVisibleAndBoundaryRestartsTheAttempt() {
        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("today", "there", "tomorrow"), Lang.EN)
        state.noteManualInput("t", Lang.EN)

        assertTrue(state.isSuppressed("today", Lang.EN))
        assertTrue(state.isSuppressed("there", Lang.EN))
        assertTrue(state.isSuppressed("tomorrow", Lang.EN))
        assertTrue(state.suppressedCandidates(Lang.EN).size == 3)

        state.noteManualInput(" ", Lang.EN)
        assertFalse(state.isSuppressed("today", Lang.EN))
        assertTrue(state.suppressedCandidates(Lang.EN).isEmpty())
    }

    @Test fun onlyCandidatesActuallyDisplayedCanBeSkipped() {
        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("visible"), Lang.EN)
        state.noteManualInput("v", Lang.EN)

        assertTrue(state.isSuppressed("visible", Lang.EN))
        assertFalse(state.isSuppressed("hidden", Lang.EN))
    }

    @Test fun aDisplayedCandidateRemainsAvailableOnlyWhileItMatchesTheNewPrefix() {
        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("today", "there"), Lang.EN)
        state.noteManualInput("t", Lang.EN)
        state.recordDisplayed(listOf("today", "tuesday"), Lang.EN)
        state.noteManualInput("o", Lang.EN)

        assertFalse(state.isSuppressed("today", Lang.EN, currentPrefix = "to"))
        assertTrue(state.isSuppressed("tuesday", Lang.EN, currentPrefix = "to"))
    }

    @Test fun arabicMatchingUsesAlefAndDiacriticNormalizationButRetainsCandidateText() {
        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("أَمَل"), Lang.AR)
        state.noteManualInput("ا", Lang.AR)

        assertTrue(state.isSuppressed("امل", Lang.AR))
        assertTrue(state.suppressedCandidates(Lang.AR).contains("أَمَل"))
    }

    @Test fun japaneseKanjiCandidateIsNotSuppressedByItsHiraganaReadingPrefix() {
        val engine = SuggestionEngine.defaultForTests(
            japaneseReadingRecords = listOf(
                JapaneseReadingRecord("にほん", "日本"), JapaneseReadingRecord("あめ", "雨"),
            ),
        )
        assertTrue(engine.japaneseReadingMatches("日本", "に"))
        assertFalse(engine.japaneseReadingMatches("雨", "に"))

        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("日本", "雨"), Lang.JA)
        state.noteManualInput("に", Lang.JA)

        assertFalse(state.isSuppressed(
            "日本", Lang.JA, currentPrefix = "に", matchesByReading = engine::japaneseReadingMatches,
        ))
        assertTrue(state.isSuppressed(
            "雨", Lang.JA, currentPrefix = "に", matchesByReading = engine::japaneseReadingMatches,
        ))
        assertEquals(setOf("雨"), state.suppressedCandidates(
            Lang.JA, currentPrefix = "に", matchesByReading = engine::japaneseReadingMatches,
        ))
    }

    @Test fun stateIsLanguageScopedAndCanBeClearedAfterSuggestionSelection() {
        val state = SuggestionAttemptSuppressionState()
        state.recordDisplayed(listOf("today"), Lang.EN)
        state.noteManualInput("t", Lang.EN)

        assertTrue(state.isSuppressed("today", Lang.EN))
        assertFalse(state.isSuppressed("today", Lang.AR))
        state.resetAttempt()
        assertFalse(state.isSuppressed("today", Lang.EN))
    }
}
