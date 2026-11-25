package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSuggestionLearningDataTest {
    @Test fun confirmedArabicWordIsRecordedImmediatelyWithItsSentenceAndPreviousWordContext() {
        val learning = LocalSuggestionLearningData(Lang.AR)

        assertTrue(learning.remember("أَبْجَد", "أنا"))

        assertEquals(1, learning.words["أَبْجَد"])
        assertEquals(listOf("أَبْجَد"), learning.recentWords)
        assertEquals(listOf("أَبْجَد"), learning.recentNextWords["انا"])
        assertEquals(listOf("أَبْجَد"), learning.recentNextWords["^ انا"])
        assertEquals(1, learning.nextWords["انا"]?.get("أَبْجَد"))
    }

    @Test fun confirmedEnglishWordUsesTheSameLearningAndSentenceStartPath() {
        val learning = LocalSuggestionLearningData(Lang.EN)

        assertTrue(learning.remember("World", "Hello,"))

        assertEquals(1, learning.words["world"])
        assertEquals(listOf("world"), learning.recentNextWords["hello"])
        assertEquals(listOf("world"), learning.recentNextWords["^ hello"])
    }

    @Test fun everyCommitPromotesTheNewestUniqueWordAcrossContexts() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("first", "")
        learning.remember("second", "a sentence.")
        learning.remember("first", "another sentence")

        assertEquals(listOf("first", "second"), learning.recentWords)
        assertEquals(2, learning.words["first"])
    }

    @Test fun equivalentArabicSpellingsAreDeduplicatedAndTheNewestSavedSpellingWins() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("إيمان", "أنا")
        learning.remember("ايمان", "أنا")

        assertEquals(1, learning.words.size)
        assertEquals(2, learning.words["ايمان"])
        assertEquals(listOf("ايمان"), learning.recentWords)
        assertEquals(listOf("ايمان"), learning.recentNextWords["انا"])
    }

    @Test fun equivalentArabicDiacriticFormsAreDeduplicatedAndNewestSpellingIsKept() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("مُحَمَّد", "أنا")
        learning.remember("محمد", "أنا")

        assertEquals(1, learning.words.size)
        assertEquals(2, learning.words["محمد"])
        assertEquals(listOf("محمد"), learning.recentWords)
    }

    @Test fun phrasesAreNeverRecordedAsSingleLearnedSuggestions() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        assertFalse(learning.remember("hello world", ""))
        assertTrue(learning.words.isEmpty())
        assertTrue(learning.nextWords.isEmpty())
    }

    @Test fun sentenceEndingMarksResetContextButCommaAndSemicolonDoNot() {
        assertEquals(listOf("two", "three", "four"), suggestionContextWords("one. two, three; four", Lang.EN))
        assertEquals(listOf("last"), suggestionContextWords("earlier! last", Lang.EN))
        assertEquals(listOf("after"), suggestionContextWords("before\nafter", Lang.EN))
        assertEquals(listOf("بعد", "الفاصلة", "والفاصلة", "المنقوطة"), suggestionContextWords("قبل. بعد، الفاصلة؛والفاصلة_المنقوطة", Lang.AR))
    }

    @Test fun sentenceStartAndOrdinaryContextHistoriesStayInTheExistingTransitionMaps() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("welcome", "")
        learning.remember("teacher", "Hello")

        assertTrue(learning.nextWords.containsKey("^ "))
        assertTrue(learning.recentNextWords.containsKey(LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT))
        assertTrue(learning.nextWords.containsKey("^ hello"))
        assertTrue(learning.nextWords.containsKey("hello"))
    }
}
