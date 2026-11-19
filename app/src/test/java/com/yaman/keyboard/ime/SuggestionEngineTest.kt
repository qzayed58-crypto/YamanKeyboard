package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineTest {
    private val engine = SuggestionEngine.defaultForTests()

    @Test fun englishPrefixReturnsThreeMatchingSuggestions() {
        val result = engine.suggest("th", "", enabled = false)
        assertEquals(3, result.size)
        assertTrue(result.all { it.lowercase().startsWith("th") })
    }

    @Test fun englishSentenceStartCapitalizesNextWord() {
        assertEquals("I", engine.suggest("", "", enabled = false).first())
    }

    @Test fun englishContextSuggestsFollowingWord() {
        assertEquals("for", engine.suggest("", "thank you", enabled = false).first())
    }

    @Test fun learnedEnglishWordsCanBeUsedOrDisabled() {
        val learned = mapOf("theremin" to 10)
        assertTrue(engine.suggest("ther", "", learned, true).any { it.equals("theremin", ignoreCase = true) })
        assertTrue(engine.suggest("ther", "", learned, false).none { it.equals("theremin", ignoreCase = true) })
    }

    @Test fun englishWordLearnedOnceIsSuggestedFromItsFirstOrSecondLetter() {
        val learnedOnce = mapOf("theremin" to 1)
        listOf("t", "th").forEach { prefix ->
            val result = engine.suggest(prefix, "", learnedOnce, enabled = true, language = Lang.EN)
            assertTrue("Expected the one-time learned word for prefix $prefix", result.any { it.equals("theremin", ignoreCase = true) })
        }
    }

    @Test fun oneLetterWordsCanBeLearnedOnlyInTheirLanguage() {
        assertTrue(isLearnableSuggestionWord("a", Lang.EN))
        assertTrue(isLearnableSuggestionWord("و", Lang.AR))
        assertFalse(isLearnableSuggestionWord("و", Lang.EN))
        assertFalse(isLearnableSuggestionWord("a", Lang.AR))
    }

    @Test fun arabicContextReturnsFourCommonFollowingWords() {
        val result = engine.suggest("", "أنا", enabled = false, language = Lang.AR)
        assertEquals(4, result.size)
        assertEquals("بخير", result.first())
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun arabicLearnedWordsAreSuggestedWithArabicPrefixes() {
        val result = engine.suggest(
            prefix = "أ",
            beforeWord = "",
            learned = mapOf("أبجد" to 100, "قهوة" to 50),
            enabled = true,
            language = Lang.AR,
        )
        assertTrue(result.any { it == "أبجد" })
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun aSingleArabicWordLearnedOnceRemainsVisibleForAnUnusualPrefix() {
        val result = engine.suggest(
            prefix = "قز",
            beforeWord = "",
            learned = mapOf("قزح" to 1),
            enabled = true,
            language = Lang.AR,
        )
        assertEquals(listOf("قزح"), result)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun learnedArabicContextCanLeadTheFourChoices() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أنا",
            learned = mapOf("المدرسة" to 20),
            enabled = true,
            learnedNextWords = mapOf("أنا" to mapOf("المدرسة" to 50)),
            language = Lang.AR,
        )
        assertEquals(4, result.size)
        assertEquals("المدرسة", result.first())
    }

    @Test fun englishSuggestionsNeverIncludeArabicLearnedWords() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "thank you",
            learned = mapOf("شكرا" to 200),
            enabled = true,
            learnedNextWords = mapOf("thank you" to mapOf("جزيلا" to 200)),
            language = Lang.EN,
        )
        assertEquals(3, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.EN) })
        assertFalse(result.any { it == "شكرا" || it == "جزيلا" })
    }

    @Test fun arabicSuggestionsNeverIncludeEnglishLearnedWords() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أنا",
            learned = mapOf("hello" to 200),
            enabled = true,
            learnedNextWords = mapOf("أنا" to mapOf("hello" to 200)),
            language = Lang.AR,
        )
        assertEquals(4, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
        assertFalse(result.any { it == "hello" })
    }

    @Test fun arabicBarStillHidesUnsupportedPrefixesWithoutLearnedMatches() {
        val result = engine.suggest(
            prefix = "ززز",
            beforeWord = "",
            learned = emptyMap(),
            enabled = true,
            language = Lang.AR,
        )
        assertTrue(result.isEmpty() || result.size == 4)
    }

    @Test fun learningDisabledDoesNotAddArabicLearnedWords() {
        val result = engine.suggest(
            prefix = "غغ",
            beforeWord = "",
            learned = mapOf("غغغ" to 50),
            enabled = false,
            language = Lang.AR,
        )
        assertTrue(result.isEmpty())
    }
}
