package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionRowsTest {
    @Test fun topRowGetsTheNextFourOlderItemsAndMiddleRowGetsThreeNewestItems() {
        val rows = splitSuggestionRows((1..9).map { "word$it" })
        assertEquals(listOf("word4", "word5", "word6", "word7"), rows.compact)
        assertEquals(listOf("word1", "word2", "word3"), rows.expanded)
        assertEquals((1..7).map { "word$it" }, rows.expanded + rows.compact)
    }

    @Test fun shortListsKeepAvailableSuggestionsWithoutPadding() {
        val rows = splitSuggestionRows(listOf("one", "two", "three", "four", "five"))
        assertEquals(listOf("four", "five"), rows.compact)
        assertEquals(listOf("one", "two", "three"), rows.expanded)
    }

    @Test fun topRowShowsEveryCandidateUntilTheSevenItemSplitApplies() {
        assertEquals(listOf("one", "two", "three", "four"), topSuggestionCandidates(listOf("one", "two", "three", "four"), true, 4))
        assertEquals(listOf("four", "five"), topSuggestionCandidates(listOf("one", "two", "three", "four", "five"), true, 4))
        assertEquals(listOf("word4", "word5", "word6", "word7"), topSuggestionCandidates((1..7).map { "word$it" }, true, 4))
        assertEquals(listOf("one", "two", "three"), topSuggestionCandidates(listOf("one", "two", "three", "four"), false, 3))
    }

    @Test fun translationShowsTheFourHighestRankedContextSuggestions() {
        val ranked = listOf("حالك", "يمكنني", "أستطيع", "أبدو", "كانت", "أوصل", "بوصل")
        assertEquals(ranked.take(4), topSuggestionCandidates(ranked, true, 4, translationInputActive = true))
        assertEquals(ranked.drop(3).take(4), topSuggestionCandidates(ranked, true, 4))
    }

    @Test fun removesEmptyAndDuplicateSuggestionsAndCapsAtSeven() {
        val rows = splitSuggestionRows(listOf("one", "", "two", "two", "three", "four", "five", "six", "seven", "eight"))
        assertEquals(listOf("four", "five", "six", "seven"), rows.compact)
        assertEquals(listOf("one", "two", "three"), rows.expanded)
    }

    @Test fun topRowSelectionsGoToTranslationOnlyWhileTranslationInputIsActive() {
        assertEquals("suggest", suggestionActionForRow(isTopRow = true, translationInputActive = false))
        assertEquals("suggest_translation", suggestionActionForRow(isTopRow = true, translationInputActive = true))
        assertEquals("suggest", suggestionActionForRow(isTopRow = false))
    }

    @Test fun middleRowCentersNewestAndPlacesPreviousRightAndThirdLeft() {
        val newestFirst = listOf("newest", "previous", "third")
        // RTL child order is physically right-to-left; LTR child order is physically left-to-right.
        assertEquals(listOf("previous", "newest", "third"), middleSuggestionChildOrder(newestFirst, rightToLeft = true))
        assertEquals(listOf("third", "newest", "previous"), middleSuggestionChildOrder(newestFirst, rightToLeft = false))
    }

    @Test fun middleRowStaysToolbarUntilInputHasTextAndReturnsWhenItIsEmpty() {
        assertEquals(false, shouldShowExpandedSuggestionToolbar(true, hasInputText = false, candidateCount = 7))
        assertEquals(true, shouldShowExpandedSuggestionToolbar(true, hasInputText = true, candidateCount = 7))
        assertEquals(false, shouldShowExpandedSuggestionToolbar(true, hasInputText = true, candidateCount = 7, translationPanelOpen = true))
        assertEquals(false, shouldShowExpandedSuggestionToolbar(false, hasInputText = true, candidateCount = 7))
        assertEquals(false, shouldShowExpandedSuggestionToolbar(true, hasInputText = true, candidateCount = 4))
    }
}
