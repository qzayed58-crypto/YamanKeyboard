package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionRowsTest {
    @Test fun splitsTheFirstFourAndNextThreeInOrder() {
        val rows = splitSuggestionRows((1..9).map { "word$it" })
        assertEquals(listOf("word1", "word2", "word3", "word4"), rows.compact)
        assertEquals(listOf("word5", "word6", "word7"), rows.expanded)
    }

    @Test fun shortListsKeepAvailableSuggestionsWithoutPadding() {
        val rows = splitSuggestionRows(listOf("one", "two", "three", "four", "five"))
        assertEquals(listOf("one", "two", "three", "four"), rows.compact)
        assertEquals(listOf("five"), rows.expanded)
    }

    @Test fun removesEmptyAndDuplicateSuggestionsAndCapsAtSeven() {
        val rows = splitSuggestionRows(listOf("one", "", "two", "two", "three", "four", "five", "six", "seven", "eight"))
        assertEquals(listOf("one", "two", "three", "four"), rows.compact)
        assertEquals(listOf("five", "six", "seven"), rows.expanded)
    }

    @Test fun middleRowStaysToolbarUntilInputHasTextAndReturnsWhenItIsEmpty() {
        assertEquals(false, shouldShowExpandedSuggestionToolbar(true, hasInputText = false, candidateCount = 7))
        assertEquals(true, shouldShowExpandedSuggestionToolbar(true, hasInputText = true, candidateCount = 7))
        assertEquals(false, shouldShowExpandedSuggestionToolbar(false, hasInputText = true, candidateCount = 7))
        assertEquals(false, shouldShowExpandedSuggestionToolbar(true, hasInputText = true, candidateCount = 4))
    }
}
