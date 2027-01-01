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

    @Test fun prefixIndexReturnsNewestFirstAndTracksSpellingForgetAndClear() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("مسلم", "أنا")
        learning.remember("مسلمة", "أنا")
        learning.remember("كتاب", "أنا")
        learning.remember("مسلمات", "أنا")
        learning.remember("إيمان", "أنا")
        learning.remember("ايمان", "أنا")

        assertEquals(listOf("مسلمات", "مسلمة", "مسلم"), learning.wordsForPrefix("مس"))
        assertEquals(listOf("ايمان"), learning.wordsForPrefix("إي"))
        assertEquals(emptyList<String>(), learning.wordsForPrefix("زز"))
        assertEquals(emptyList<String>(), learning.wordsForPrefix(""))

        learning.forget("مسلمة")
        assertEquals(listOf("مسلمات", "مسلم"), learning.wordsForPrefix("مس"))

        learning.clear()
        assertEquals(emptyList<String>(), learning.wordsForPrefix("مس"))
    }

    @Test fun prefixIndexRebuildsAfterDirectMapLoad() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.words["قديم"] = 1
        learning.words["قلم"] = 2
        learning.rebuildIndexes()

        assertEquals(listOf("قلم", "قديم"), learning.wordsForPrefix("ق"))
        assertTrue(learning.remember("قلم", "هذا"))
        assertEquals(3, learning.words["قلم"])
        assertEquals(listOf("قلم", "قديم"), learning.wordsForPrefix("ق"))
    }

    @Test fun transitionCapKeepsWeakestChoiceAndCountsAfterTrim() {
        val learning = LocalSuggestionLearningData(
            language = Lang.EN,
            maxTransitions = 4,
        )
        learning.remember("one", "")
        learning.remember("two", "one")
        learning.remember("three", "one two")
        learning.remember("four", "one two three")
        learning.remember("five", "one two three four")

        val total = learning.nextWords.values.sumOf { it.size }
        assertTrue(total <= 4)
        // A later word still records and trims without the count drifting.
        learning.remember("six", "five")
        assertTrue(learning.nextWords.values.sumOf { it.size } <= 4)
        assertEquals(listOf("six"), learning.recentNextWords["five"])
    }

    @Test fun expandedRetentionDefaultsAndFreshContextProtectedFromSelfEviction() {
        assertEquals(3000, LocalSuggestionLearningData.DEFAULT_MAX_WORDS)
        assertEquals(25_000, LocalSuggestionLearningData.DEFAULT_MAX_TRANSITIONS)
        assertEquals(80, LocalSuggestionLearningData.MAX_FOLLOWERS_PER_CONTEXT)

        val learning = LocalSuggestionLearningData(
            language = Lang.AR,
            maxTransitions = 5,
        )
        learning.remember("قديمة", "كلمة")
        learning.remember("جديدة", "سياق")
        // The just-linked context must survive trimming over older untouched contexts.
        assertEquals(listOf("جديدة"), learning.recentNextWords["سياق"])
        assertEquals(1, learning.nextWords["سياق"]?.get("جديدة"))
    }
}
