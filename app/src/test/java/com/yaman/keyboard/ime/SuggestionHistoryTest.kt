package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionHistoryTest {
    @Test fun migrationPreservesKnownRecencyAndBackfillsUpToSevenFromCounts() {
        val savedRecent = listOf("latest", "second", "third", "fourth")
        val counts = linkedMapOf(
            "older-most-used" to 90,
            "latest" to 80,
            "second" to 70,
            "older-next" to 60,
            "third" to 50,
            "fourth" to 40,
            "older-third" to 30,
            "not-needed" to 20,
        )

        assertEquals(
            listOf("latest", "second", "third", "fourth", "older-most-used", "older-next", "older-third"),
            expandRecentSuggestionHistory(savedRecent, counts),
        )
    }
}
