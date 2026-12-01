package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressiveSuggestionCandidatesTest {
    private fun matches(candidate: String, prefix: String): Boolean =
        normalizeSuggestionText(candidate, Lang.TR).startsWith(normalizeSuggestionText(prefix, Lang.TR))

    @Test
    fun extendingPrefixRetainsOnlyStillMatchingCandidatesThenFillsNewSlots() {
        val state = ProgressiveSuggestionCandidates()
        assertEquals(
            listOf("merhaba", "mutlu", "millet"),
            state.apply(
                language = Lang.TR,
                context = "",
                prefix = "m",
                candidates = listOf("merhaba", "mutlu", "millet", "mavi"),
                maxSuggestions = 3,
                matchesPrefix = ::matches,
            ),
        )

        assertEquals(
            listOf("merhaba", "merak", "merkez"),
            state.apply(
                language = Lang.TR,
                context = "",
                prefix = "me",
                candidates = listOf("merak", "merkez", "mektup"),
                maxSuggestions = 3,
                matchesPrefix = ::matches,
            ),
        )
    }

    @Test
    fun backspaceAndContextChangesStartFreshWithCurrentPrefixRanking() {
        val state = ProgressiveSuggestionCandidates()
        state.apply(Lang.TR, "", "me", listOf("merhaba", "merak"), 7, ::matches)

        assertEquals(
            listOf("mutlu", "mavi"),
            state.apply(Lang.TR, "", "m", listOf("mutlu", "mavi"), 7, ::matches),
        )
        assertEquals(
            listOf("mahalle"),
            state.apply(Lang.TR, "ev ", "ma", listOf("mahalle"), 7, ::matches),
        )
    }
}
