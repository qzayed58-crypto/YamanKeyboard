package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun suggestionsAreRecomputedFromEachCurrentQueryPrefix() {
        val requestedPrefixes = mutableListOf<String>()
        fun suggestions(query: String): List<String> = GoogleSearchSuggestionsPolicy.suggestionsForQuery(
            query = query,
            selectionStart = query.length,
            selectionEnd = query.length,
            initialSuggestions = { listOf("initial") },
            suggestionsForText = { beforeCursor ->
                requestedPrefixes += beforeCursor
                when (suggestionPrefix(beforeCursor)) {
                    "ca" -> listOf("cat", "cafe")
                    "co" -> listOf("coffee", "cocoa")
                    else -> emptyList()
                }
            },
        )

        val first = suggestions("ca")
        val second = suggestions("co")

        assertEquals(listOf("ca", "co"), requestedPrefixes)
        assertEquals(listOf("cat", "cafe"), first)
        assertEquals(listOf("coffee", "cocoa"), second)
        assertTrue(first != second)
    }

    @Test fun suggestionsUseTextBeforeTheCaretAndHideForAnActiveSelection() {
        val query = "search for coffee"
        assertEquals("search for cof", GoogleSearchSuggestionsPolicy.textBeforeCursor(query, 14, 14))
        assertEquals(null, GoogleSearchSuggestionsPolicy.textBeforeCursor(query, 7, 11))
    }

    @Test fun emptySearchCanKeepTheInitialSuggestions() {
        val initial = GoogleSearchSuggestionsPolicy.suggestionsForQuery(
            query = "",
            selectionStart = 0,
            selectionEnd = 0,
            initialSuggestions = { listOf("first", "second") },
            suggestionsForText = { error("The provider should not be called for an empty query") },
        )
        assertEquals(listOf("first", "second"), initial)
    }
}
