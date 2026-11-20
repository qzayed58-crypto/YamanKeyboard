package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionSuppressionTest {
    @Test fun deletedSuggestionStaysHiddenAcrossReloadAndContextChanges() {
        val state = SuggestionSuppressionState()
        assertTrue(state.suppress("الاقتراح الافتراضي"))
        val reloaded = SuggestionSuppressionState(state.hiddenCandidates())

        assertTrue(reloaded.isSuppressed("الاقتراح الافتراضي"))
        reloaded.noteManualInput("سياق مختلف ")
        assertTrue(reloaded.isSuppressed("الاقتراح الافتراضي"))
    }

    @Test fun storedCandidateRemainsHiddenUntilManualInputCompletesIt() {
        val state = SuggestionSuppressionState(setOf("today"))
        assertTrue(state.isSuppressed("today"))
        state.noteManualInput("tod")
        assertTrue(state.isSuppressed("today"))
    }

    @Test fun onlyFullManualPhraseAtBoundaryMakesItEligibleAgain() {
        val state = SuggestionSuppressionState()
        state.suppress("في المدرسة اليوم")
        state.noteManualInput("في المدر")
        assertTrue(state.isSuppressed("في المدرسة اليوم"))

        state.noteManualInput("سة اليوم")
        assertTrue(state.isSuppressed("في المدرسة اليوم"))
        assertTrue(state.noteManualInput(" "))
        assertFalse(state.isSuppressed("في المدرسة اليوم"))
    }

    @Test fun matchingPrefixInsideAnotherWordDoesNotUnsuppressSuggestion() {
        val state = SuggestionSuppressionState()
        state.suppress("the")
        state.noteManualInput("there ")
        assertTrue(state.isSuppressed("the"))

        state.resetManualProgress()
        state.noteManualInput("the ")
        assertFalse(state.isSuppressed("the"))
    }

    @Test fun fullPhraseIsMatchedWithCaseFoldingAndAWordBoundary() {
        val state = SuggestionSuppressionState()
        state.suppress("hello world")
        state.noteManualInput("Say HELLO WORLD.")
        assertFalse(state.isSuppressed("hello world"))
    }
}
