package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionRepeatPolicyTest {
    @Test fun countDefaultsToTenAndStaysWithinOneToOneThousand() {
        assertEquals(10, SuggestionRepeatPolicy.DEFAULT_COUNT)
        assertEquals(1, SuggestionRepeatPolicy.normalizeCount(0))
        assertEquals(1, SuggestionRepeatPolicy.normalizeCount(1))
        assertEquals(1000, SuggestionRepeatPolicy.normalizeCount(1000))
        assertEquals(1000, SuggestionRepeatPolicy.normalizeCount(1200))
    }

    @Test fun repeatedSuggestionCopiesUseExactlyOneSpaceAndNoComma() {
        assertEquals("مرحبا مرحبا مرحبا", SuggestionRepeatPolicy.repeatedText("  مرحبا  ", 3))
        assertEquals("مرحبا", SuggestionRepeatPolicy.repeatedText("مرحبا", 1))
        assertEquals("A phrase A phrase", SuggestionRepeatPolicy.repeatedText("A phrase", 2))
    }

    @Test fun emptySuggestionsAreNotInserted() {
        assertEquals("", SuggestionRepeatPolicy.repeatedText("   ", 10))
    }

    @Test fun repeatedSuggestionsFollowTheActiveSuggestionDestination() {
        assertEquals(
            SuggestionRepeatDestination.HOST,
            SuggestionRepeatPolicy.insertionDestination(null, googleSearchActive = false, translationInputActive = false),
        )
        assertEquals(
            SuggestionRepeatDestination.TRANSLATION,
            SuggestionRepeatPolicy.insertionDestination("translate", googleSearchActive = false, translationInputActive = true),
        )
        assertEquals(
            SuggestionRepeatDestination.HOST,
            SuggestionRepeatPolicy.insertionDestination("translate", googleSearchActive = false, translationInputActive = false),
        )
        assertEquals(
            SuggestionRepeatDestination.GOOGLE_SEARCH,
            SuggestionRepeatPolicy.insertionDestination("google", googleSearchActive = true, translationInputActive = false),
        )
        assertEquals(
            SuggestionRepeatDestination.GOOGLE_SEARCH,
            SuggestionRepeatPolicy.insertionDestination(
                "clip",
                googleSearchActive = true,
                translationInputActive = false,
                clipboardReturnPanel = "google",
            ),
        )
        assertEquals(
            SuggestionRepeatDestination.HOST,
            SuggestionRepeatPolicy.insertionDestination("google", googleSearchActive = false, translationInputActive = false),
        )
        assertEquals(
            SuggestionRepeatDestination.AI,
            SuggestionRepeatPolicy.insertionDestination("ai", googleSearchActive = false, translationInputActive = false),
        )
        assertEquals(
            SuggestionRepeatDestination.TRANSLATION,
            SuggestionRepeatPolicy.insertionDestination(
                "clip",
                googleSearchActive = false,
                translationInputActive = false,
                clipboardReturnPanel = "translate",
            ),
        )
    }
}
