package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSearchPolicyTest {
    @Test fun blankQueryReturnsTheWholeHistoryInItsOriginalOrder() {
        val items = listOf("First" to false, "Second" to true)
        assertEquals(listOf(0, 1), ClipboardSearchPolicy.matchingIndices(items, "  "))
    }

    @Test fun queryFiltersCopiedTextCaseInsensitivelyWithoutChangingHistoryOrder() {
        val items = listOf("Alpha note" to false, "Beta note" to true, "alpha copy" to false)
        assertEquals(listOf(0, 2), ClipboardSearchPolicy.matchingIndices(items, "ALPHA"))
    }

    @Test fun arabicSearchIgnoresDiacriticsAndTatweel() {
        val items = listOf("بِسْمِ اللَّهِ" to false, "الحمد لله" to true)
        assertEquals(listOf(0), ClipboardSearchPolicy.matchingIndices(items, "بسم الله"))
    }

    @Test fun searchSuggestionsKeepFourNonblankDistinctEntries() {
        assertEquals(listOf("one", "two", "three", "four"), ClipboardSearchPolicy.suggestions(
            listOf("one", "", "two", "one", "three", "four", "five"),
        ))
        assertTrue(ClipboardSearchPolicy.suggestions(emptyList()).isEmpty())
    }
}
