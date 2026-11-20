package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineSevenTest {
    private val engine = SuggestionEngine.defaultForTests()

    @Test fun sevenSuggestionModeCanReturnSevenEnglishCandidates() {
        val result = engine.suggest(prefix = "t", beforeWord = "", language = Lang.EN, maxSuggestions = 7)
        assertEquals(7, result.size)
        assertTrue(result.all { it.startsWith("t", ignoreCase = true) })
    }

    @Test fun normalEnglishModeRemainsThreeCandidates() {
        val result = engine.suggest(prefix = "t", beforeWord = "", language = Lang.EN)
        assertEquals(3, result.size)
    }

    @Test fun sevenSuggestionArabicModeCanReturnSevenCandidates() {
        val result = engine.suggest(prefix = "أ", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(7, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }
}
