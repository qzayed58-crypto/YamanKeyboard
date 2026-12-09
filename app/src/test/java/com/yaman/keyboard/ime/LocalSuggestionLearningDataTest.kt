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

    @Test fun clearOnlyEmptiesTheMapsOwnedByThatLanguage() {
        val turkish = LocalSuggestionLearningData(
            language = Lang.TR,
            words = linkedMapOf("merhaba" to 2),
            nextWords = linkedMapOf("selam" to linkedMapOf("merhaba" to 1)),
            recentNextWords = linkedMapOf("~" to mutableListOf("merhaba")),
        )
        val indonesian = LocalSuggestionLearningData(
            language = Lang.ID,
            words = linkedMapOf("halo" to 3),
            nextWords = linkedMapOf("apa" to linkedMapOf("kabar" to 2)),
            recentNextWords = linkedMapOf("~" to mutableListOf("halo")),
        )

        turkish.clear()

        assertTrue(turkish.words.isEmpty())
        assertTrue(turkish.nextWords.isEmpty())
        assertTrue(turkish.recentNextWords.isEmpty())
        assertEquals(mapOf("halo" to 3), indonesian.words)
        assertEquals(mapOf("apa" to mapOf("kabar" to 2)), indonesian.nextWords)
        assertEquals(listOf("halo"), indonesian.recentWords)
    }

    @Test fun japaneseKanjiAndHiraganaSelectionsKeepTheirContextsLocallyAndCanBeCleared() {
        val learning = LocalSuggestionLearningData(Lang.JA)

        assertTrue(learning.remember("日本語", "学校"))
        assertTrue(learning.remember("にほんご", "日本語"))

        assertEquals(1, learning.words["日本語"])
        assertEquals(1, learning.words["にほんご"])
        assertEquals(listOf("日本語"), learning.recentNextWords["学校"])
        assertEquals(listOf("にほんご"), learning.recentNextWords["日本語"])
        assertEquals(listOf("にほんご", "日本語"), learning.recentWords)

        learning.clear()

        assertTrue(learning.words.isEmpty())
        assertTrue(learning.nextWords.isEmpty())
        assertTrue(learning.recentNextWords.isEmpty())
    }

    @Test fun japaneseLearningRejectsBlockedWordsAndPrunesBlockedStoredContext() {
        val blocked = ArabicWordExclusionPolicy.fromEntries(listOf("日本語"))
        val learning = LocalSuggestionLearningData(
            language = Lang.JA,
            words = linkedMapOf("日本語" to 2, "学校" to 1),
            nextWords = linkedMapOf(
                "日本語" to linkedMapOf("学校" to 1),
                "学校" to linkedMapOf("日本語" to 1),
            ),
            recentNextWords = linkedMapOf(
                "日本語" to mutableListOf("学校"),
                LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT to mutableListOf("日本語", "学校"),
            ),
            wordExclusionPolicy = { blocked },
        )

        assertFalse(learning.remember("日本語", "学校"))
        assertTrue(learning.pruneBlockedEntries())

        assertFalse(learning.words.containsKey("日本語"))
        assertFalse(learning.nextWords.containsKey("日本語"))
        assertFalse(learning.nextWords["学校"].orEmpty().containsKey("日本語"))
        assertFalse(learning.recentNextWords.values.flatten().contains("日本語"))
        assertTrue(learning.recentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty().contains("学校"))
    }
}
