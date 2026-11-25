package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleSearchSuggestionsPolicyTest {
    @Test fun snapshotRetainsSevenSearchChoices() {
        assertEquals(
            listOf("one", "two", "three", "four", "five", "six", "seven"),
            GoogleSearchSuggestionsPolicy.snapshot(listOf("one", "two", "three", "four", "five", "six", "seven", "eight")),
        )
    }

    @Test fun snapshotKeepsShortListsAndAllowsEmptyRows() {
        assertEquals(listOf("first", "second"), GoogleSearchSuggestionsPolicy.snapshot(listOf("first", "second")))
        assertEquals(emptyList<String>(), GoogleSearchSuggestionsPolicy.snapshot(emptyList()))
    }
}
