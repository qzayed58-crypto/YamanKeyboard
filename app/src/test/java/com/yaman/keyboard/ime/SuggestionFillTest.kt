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
}
