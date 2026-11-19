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
        assertTrue(engine.suggest("ther", "", learned, true).any { it.equals("theremin", ignoreCase = true) })
        assertTrue(engine.suggest("ther", "", learned, false).none { it.equals("theremin", ignoreCase = true) })
    }

    @Test fun learnedArabicWordsMatchArabicPrefixes() {
        val result = engine.suggest(
            prefix = "كت",
            beforeWord = "",
            learned = mapOf("كتاب" to 5, "قهوة" to 3),
            enabled = true,
            includeBundledEnglish = false,
        )
        assertEquals(listOf("كتاب"), result)
    }

    @Test fun learnedContextSuggestsTheUsersNextWord() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "سافرت إلى",
            learned = mapOf("المدرسة" to 2),
            enabled = true,
            learnedNextWords = mapOf("سافرت إلى" to mapOf("المدرسة" to 5)),
            includeBundledEnglish = false,
        )
        assertEquals("المدرسة", result.first())
    }

    @Test fun learnedArabicWordsAreNotSuggestedWhenLearningIsDisabled() {
        val result = engine.suggest(
            prefix = "كت",
            beforeWord = "",
            learned = mapOf("كتاب" to 5),
            enabled = false,
            includeBundledEnglish = false,
        )
        assertTrue(result.isEmpty())
    }
}
