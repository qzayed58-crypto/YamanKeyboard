package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JapaneseSuggestionIndexTest {
    private val records = listOf(
        JapaneseReadingRecord("にほん", "日本"),
        JapaneseReadingRecord("にほん", "日本語"),
        JapaneseReadingRecord("にほんご", "日本語"),
        JapaneseReadingRecord("ニホン", "日本"),
        JapaneseReadingRecord("ねこ", "猫"),
        JapaneseReadingRecord("かな", "かな"),
        JapaneseReadingRecord("nihon", "Nihon"),
    )

    @Test fun mapsHiraganaPrefixesToAttestedKanjiForms() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(listOf("日本", "日本語"), index.suggest("にほ", maxSuggestions = 5))
        assertEquals(listOf("猫"), index.suggest("ねこ"))
        assertTrue(index.suggest("n").isEmpty())
        assertTrue(index.suggest("abc").isEmpty())
    }

    @Test fun candidatePrefixMatchingUsesTheJapaneseReading() {
        val index = JapaneseSuggestionIndex(records)
        assertTrue(index.matchesInput("日本", "にほ"))
        assertFalse(index.matchesInput("猫", "にほ"))
    }

    @Test fun ranksLearnedChoicesAndHonorsSuppression() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(
            listOf("日本語", "日本"),
            index.suggest("にほ", learned = mapOf("日本語" to 4)),
        )
        assertEquals(
            listOf("日本語"),
            index.suggest("にほ", maxSuggestions = 7, suppressedCandidates = setOf("日本")),
        )
    }

    @Test fun validatesJapaneseMixedScriptsAndReadings() {
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("日本語"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("ひらがな"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("カタカナ"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("猫カフェ"))
        assertFalse(JapaneseScriptPolicy.isJapaneseWord("Nihon"))
        assertFalse(JapaneseScriptPolicy.isJapaneseWord("日本語!"))
        assertEquals("ねこ", JapaneseScriptPolicy.normalizeReading("ネコ"))
        assertTrue(JapaneseScriptPolicy.isHiraganaReading("ねこー"))
        assertFalse(JapaneseScriptPolicy.isHiraganaReading("猫"))
    }
}
