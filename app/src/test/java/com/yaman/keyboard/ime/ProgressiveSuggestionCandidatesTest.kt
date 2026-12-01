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

    @Test
    fun chineseContinuityRetainsMatchingChoicesButKeepsExactSyllablesAheadOfLongerWords() {
        val index = ChinesePinyinIndex(
            listOf(
                ChinesePinyinRecord("你好", "ni3 hao3"),
                ChinesePinyinRecord("你", "ni3"),
                ChinesePinyinRecord("泥", "ni2"),
            ),
        )
        val state = ProgressiveSuggestionCandidates()
        val matchesPinyin: (String, String) -> Boolean = { candidate, prefix ->
            index.readingForPrefix(candidate, prefix) != null
        }
        val exactSyllableFirst: (String, String) -> Int = { candidate, prefix ->
            if (index.isExactSingleSyllableMatch(candidate, prefix)) 0 else 1
        }

        state.apply(
            language = Lang.ZH,
            context = "",
            prefix = "n",
            candidates = listOf("你好", "你", "泥"),
            maxSuggestions = 7,
            matchesPrefix = matchesPinyin,
            rank = exactSyllableFirst,
        )
        val fullSyllable = state.apply(
            language = Lang.ZH,
            context = "",
            prefix = "ni",
            candidates = index.suggest("ni", maxSuggestions = 7),
            maxSuggestions = 7,
            matchesPrefix = matchesPinyin,
            rank = exactSyllableFirst,
        )
        val toned = state.apply(
            language = Lang.ZH,
            context = "",
            prefix = "nǐ",
            candidates = index.suggest("nǐ", maxSuggestions = 7),
            maxSuggestions = 7,
            matchesPrefix = matchesPinyin,
            rank = exactSyllableFirst,
        )

        assertEquals(listOf("你", "泥", "你好"), fullSyllable)
        assertEquals(listOf("你", "你好"), toned)
    }

    @Test
    fun chineseContinuityKeepsCandidatesMatchingAnInternalPinyinOccurrence() {
        val index = ChinesePinyinIndex(
            listOf(
                ChinesePinyinRecord("迷你", "mi2 ni3"),
                ChinesePinyinRecord("你", "ni3"),
            ),
        )
        val state = ProgressiveSuggestionCandidates()
        val atN = state.apply(
            language = Lang.ZH,
            context = "",
            prefix = "n",
            candidates = listOf("迷你", "你"),
            maxSuggestions = 7,
            matchesPrefix = index::matchesSuggestionInput,
        )
        val atNi = state.apply(
            language = Lang.ZH,
            context = "",
            prefix = "ni",
            candidates = listOf("你"),
            maxSuggestions = 7,
            matchesPrefix = index::matchesSuggestionInput,
        )

        assertEquals(listOf("迷你", "你"), atN)
        assertEquals(listOf("迷你", "你"), atNi)
        assertEquals(true, index.matchesSuggestionInput("迷你", "nǐ"))
        assertEquals(false, index.matchesSuggestionInput("迷你", "ní"))
    }
}
