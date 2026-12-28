package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionFillTest {
    private val engine = SuggestionEngine.defaultForTests()

    @Test fun emptyPrefixFillsSevenForANewContext() {
        assertEquals(7, engine.fillSuggestions(emptyList(), "", "", Lang.AR, 7).size)
    }

    @Test fun userSuggestionsStayFirstAndHiddenWordsStayOut() {
        val filled = engine.fillSuggestions(listOf("مرحبا"), "", "", Lang.AR, 7, setOf("في"))
        assertEquals("مرحبا", filled.first())
        assertEquals(false, "في" in filled)
    }

    @Test fun unknownLettersKeepOnlyTheTypedWord() {
        assertEquals(listOf("qzxqzx"), engine.fillSuggestions(emptyList(), "qzxqzx", "", Lang.EN, 7))
    }

    private val global = LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT

    @Test fun typingPutsTheMostRecentlyUsedMatchFirst() {
        val ordered = engine.orderByRecency(
            listOf("مرحلة", "مرة", "مرحبا"), "مر", "", Lang.AR,
            mapOf(global to listOf("مرحبا", "بيت", "مريم")), listOf("مرحبا", "مريم", "مرسى"), 7,
        )
        assertEquals(listOf("مرحبا", "مريم", "مرسى", "مرحلة", "مرة"), ordered)
    }

    @Test fun afterSpaceContextFollowersComeBeforeOtherRecentWords() {
        val ordered = engine.orderByRecency(
            listOf("في", "من"), "", "ذهبت ", Lang.AR,
            mapOf("ذهبت" to listOf("إلى"), global to listOf("ذهبت", "مدرسة", "إلى")), emptyList(), 7,
        )
        assertEquals(listOf("إلى", "مدرسة", "في", "من"), ordered)
    }

    @Test fun contextStillLeadsWhileTypingLetters() {
        val ordered = engine.orderByRecency(
            listOf("من"), "م", "ذهبت إلى ", Lang.AR,
            mapOf(
                contextKey(listOf("إلى"), Lang.AR) to listOf("مكتبي"),
                contextKey(listOf("ذهبت", "إلى"), Lang.AR) to listOf("مدرستي"),
                global to listOf("مسجد", "مكتبي"),
            ),
            listOf("مسجد", "مكتبي", "مدرستي"), 7,
        )
        assertEquals(listOf("مدرستي", "مكتبي", "مسجد", "من"), ordered)
    }
}
