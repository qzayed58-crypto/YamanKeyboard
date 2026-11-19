package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineTest {
    private val engine = SuggestionEngine.defaultForTests()

    @Test fun prefixReturnsMatchingSuggestions() {
        val result = engine.suggest("th", "", enabled = false)
        assertTrue(result.isNotEmpty())
        assertTrue(result.all { it.lowercase().startsWith("th") })
    }

    @Test fun sentenceStartCapitalizesNextWord() {
        assertEquals("I", engine.suggest("", "", enabled = false).first())
    }

    @Test fun contextSuggestsFollowingWord() {
        assertEquals("for", engine.suggest("", "thank you", enabled = false).first())
    }

    @Test fun learnedWordsCanBeUsedOrDisabled() {
        val learned = mapOf("theremin" to 10)
        assertTrue("Theremin" in engine.suggest("ther", "", learned, true))
        assertTrue("Theremin" !in engine.suggest("ther", "", learned, false))
    }
}
