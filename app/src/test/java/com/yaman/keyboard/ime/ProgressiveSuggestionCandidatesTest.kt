package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun arabicProgressionReusesMatchingCandidatesAndOnlyNeedsSearchForMissingSlots() {
        val state = ProgressiveSuggestionCandidates()
        val arabicMatches: (String, String) -> Boolean = { candidate, prefix ->
            normalizeSuggestionText(candidate, Lang.AR)
                .startsWith(normalizeSuggestionText(prefix, Lang.AR))
        }
        val initial = listOf("من", "منه", "مسلم", "مميز", "مكتبة", "مدرسة", "مراجعة")
        assertEquals(initial, state.apply(Lang.AR, "أنا", "م", initial, 7, arabicMatches))

        val retained = state.reusablePrefixCandidates(
            language = Lang.AR,
            context = "أنا",
            prefix = "مك",
            maxSuggestions = 20,
            matchesPrefix = arabicMatches,
        )
        assertEquals(listOf("مكتبة"), retained)
        assertTrue(retained.orEmpty().size <= 7)
        assertEquals(
            listOf("مكتبة", "مكمل", "مكيف"),
            state.apply(Lang.AR, "أنا", "مك", listOf("مكمل", "مكيف"), 7, arabicMatches),
        )
        assertNull(state.reusablePrefixCandidates(Lang.AR, "أنا", "م", 7, arabicMatches))
        assertNull(state.reusablePrefixCandidates(Lang.AR, "هو", "مكت", 7, arabicMatches))
    }

    @Test
    fun arabicProgressionCanReuseAFullSevenWordRowWithoutAnotherLookup() {
        val state = ProgressiveSuggestionCandidates()
        val arabicMatches: (String, String) -> Boolean = { candidate, prefix ->
            normalizeSuggestionText(candidate, Lang.AR)
                .startsWith(normalizeSuggestionText(prefix, Lang.AR))
        }
        val initial = listOf("كتاب", "كتابة", "كتلة", "كتابه", "كتبي", "كتابي", "كتبوا")
        state.apply(Lang.AR, "", "ك", initial, 7, arabicMatches)

        assertEquals(
            initial,
            state.reusablePrefixCandidates(Lang.AR, "", "كت", 7, arabicMatches),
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
    fun japaneseBackspaceRestoresCandidatesFromTheEarlierPrefix() {
        val state = ProgressiveSuggestionCandidates()
        val japaneseMatches: (String, String) -> Boolean = { candidate, prefix -> candidate.startsWith(prefix) }
        val earlier = listOf("かき", "かく", "かさ")

        assertEquals(earlier, state.apply(Lang.JA, "", "か", earlier, 7, japaneseMatches))
        assertEquals(listOf("かき"), state.apply(Lang.JA, "", "かき", listOf("かき"), 7, japaneseMatches))
        assertEquals(earlier, state.apply(Lang.JA, "", "か", emptyList(), 7, japaneseMatches))
    }

    @Test
    fun chineseProgressionKeepsWordsAndClearsResultsForInvalidSyllables() {
        val index = ChinesePinyinIndex(
            listOf(
                ChinesePinyinRecord("你", "ni3"),
                ChinesePinyinRecord("泥", "ni2"),
                ChinesePinyinRecord("你好", "ni3 hao3"),
            ),
        )
        val state = ProgressiveSuggestionCandidates()
        val matchesPinyin: (String, String) -> Boolean = index::matchesSuggestionInput

        val initial = state.apply(Lang.ZH, "", "n", index.suggest("n"), 7, matchesPinyin)
        val complete = state.apply(Lang.ZH, "", "ni", index.suggest("ni"), 7, matchesPinyin)
        val invalid = state.apply(Lang.ZH, "", "nix", index.suggest("nix"), 7, matchesPinyin)

        assertEquals(listOf("你", "泥", "你好", "", "", "", ""), initial)
        assertEquals(listOf("你", "泥", "你好", "", "", "", ""), complete)
        assertTrue(complete.contains("你好"))
        assertEquals(emptyList<String>(), invalid)
    }

    @Test
    fun chineseProgressionKeepsSurvivorsInPlaceAndFillsCenterBeforeTheTopRow() {
        val state = ProgressiveSuggestionCandidates()
        val initial = listOf("甲", "乙", "丙", "丁", "戊", "己", "庚")
        val newCandidates = listOf("辛", "壬", "癸", "子", "丑", "寅", "卯")
        state.apply(Lang.ZH, "", "n", initial, 7, matchesPrefix = { _, _ -> true })

        val survivors = setOf("乙", "丙", "戊", "己", "庚")
        val next = state.apply(
            Lang.ZH,
            "",
            "ni",
            newCandidates,
            7,
            matchesPrefix = { candidate, _ -> candidate in survivors || candidate in newCandidates },
        )

        assertEquals(listOf("辛", "乙", "丙", "壬", "戊", "己", "庚"), next)
    }
}
