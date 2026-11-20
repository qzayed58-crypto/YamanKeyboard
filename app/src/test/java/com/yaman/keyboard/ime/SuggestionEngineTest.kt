package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineTest {
    private val engine = SuggestionEngine.defaultForTests()
    private val dialectCorpus = ArabicDialectSuggestions.fromText(
        """
            1. اللهجة السعودية (4 جملة وتعبير)
            وش السالفة يا رجال بعدين روح البيت قبل المغرب
            وين رايح الحين
            والله انك صادق
            وضعك اليوم جميل
        """.trimIndent(),
    )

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

    @Test fun englishSuggestionsRemainSingleWordCandidates() {
        assertTrue(isSuggestionCandidateForLanguage("theremin", Lang.EN))
        assertFalse(isSuggestionCandidateForLanguage("thank you", Lang.EN))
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

    @Test fun arabicContextSuggestionsKeepTheLatestFourCompletionsInOrder() {
        val latest = listOf("قلت", "عملت", "فعلت", "فهمت")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أيش",
            enabled = true,
            learnedNextWords = mapOf("أيش" to mapOf("قلت" to 1, "عملت" to 100, "فعلت" to 50, "فهمت" to 20)),
            language = Lang.AR,
            learnedRecentNextWords = mapOf("أيش" to latest),
        )
        assertEquals(latest, result)
    }

    @Test fun arabicThreeWordContextKeepsItsLatestFourCompletions() {
        val latest = listOf("بخير", "الحمد لله", "تمام", "إن شاء الله")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "إن شاء الله",
            enabled = true,
            learnedNextWords = mapOf("إن شاء الله" to mapOf("بخير" to 1, "الحمد لله" to 20, "تمام" to 50, "إن شاء الله" to 100)),
            language = Lang.AR,
            learnedRecentNextWords = mapOf("إن شاء الله" to latest),
        )
        assertEquals(latest, result)
    }

    @Test fun oneLetterArabicPrefixCanMatchARecentlyUsedContextWord() {
        val result = engine.suggest(
            prefix = "ق",
            beforeWord = "أيش",
            language = Lang.AR,
            learnedRecentNextWords = mapOf("أيش" to listOf("قلت", "فهمت", "فعلت", "عملت")),
        )
        assertEquals(listOf("قلت"), result)
    }

    @Test fun shortArabicPhrasesAreAllowedAsContextSuggestions() {
        assertTrue(isSuggestionLanguageCandidate("كيف أبدأ الآن", Lang.AR))
        assertTrue(isSuggestionCandidateForLanguage("كيف أبدأ الآن", Lang.AR))
        assertFalse(isSuggestionLanguageCandidate("how do I start", Lang.AR))
        val result = engine.suggest(
            prefix = "كيف",
            beforeWord = "أيش",
            language = Lang.AR,
            learnedRecentNextWords = mapOf("أيش" to listOf("كيف أبدأ", "قلت", "فعلت", "عملت")),
        )
        assertEquals("كيف أبدأ", result.first())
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
            learnedRecentNextWords = mapOf("thank you" to listOf("شكرا")),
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
            learnedRecentNextWords = mapOf("أنا" to listOf("hello")),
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

    @Test fun dialectSeedsOfferOneWordAtATimeAndOnlyUnlockRemainderAfterTwoAcceptedWords() {
        val dialectEngine = SuggestionEngine.defaultForTests(dialectCorpus)
        val firstStep = dialectEngine.suggest("و", "", enabled = true, language = Lang.AR)
        assertEquals(4, firstStep.size)
        assertTrue(firstStep.all { ' ' !in it })

        val secondStep = dialectEngine.suggest("", "وش", enabled = true, language = Lang.AR)
        assertTrue(secondStep.isNotEmpty())
        assertTrue(secondStep.all { ' ' !in it })

        val beforeSecondTap = dialectEngine.suggest("", "وش السالفة", enabled = true, language = Lang.AR)
        assertFalse(beforeSecondTap.contains("يا رجال"))

        val afterSecondTap = dialectEngine.suggest(
            prefix = "",
            beforeWord = "وش السالفة",
            enabled = true,
            language = Lang.AR,
            acceptedDialectPrefixes = setOf(listOf("وش", "السالفة")),
        )
        assertEquals(4, afterSecondTap.size)
        assertEquals(4, afterSecondTap.toSet().size)
        assertEquals(1, afterSecondTap.count { ' ' in it })
        assertEquals("يا رجال بعدين روح البيت قبل المغرب", afterSecondTap.last())
    }

    @Test fun aUsedArabicPhraseIsPromotedAsAPersonalFavoriteFromItsFirstTypedCharacters() {
        val result = engine.suggest(
            prefix = "وش",
            beforeWord = "",
            enabled = true,
            language = Lang.AR,
            personalArabicPhrases = mapOf("وش السالفة يا رجال" to 5),
        )
        assertEquals("وش السالفة يا رجال", result.first())
    }

    @Test fun tenDismissalsHidePhraseAndKeepUsefulPersonalThenCommunityAlternatives() {
        val result = engine.suggest(
            prefix = "كيف",
            beforeWord = "",
            enabled = true,
            language = Lang.AR,
            personalArabicPhrases = mapOf("كيف حالك" to 100, "كيف أخبارك" to 20),
            communityWords = listOf("كيفك"),
            dismissedArabicPhraseCounts = mapOf("كيف حالك" to 10),
        )

        assertFalse("كيف حالك" in result)
        assertEquals("كيف أخبارك", result.first())
        assertTrue("كيفك" in result)
        assertTrue(result.size >= 2)
        assertEquals(result.size, result.distinct().size)
    }

    @Test fun immediateDismissalHidesOnlyTheCurrentArabicPhraseWithoutRaisingCommunityPriority() {
        val result = engine.suggest(
            prefix = "كيف",
            beforeWord = "",
            enabled = true,
            language = Lang.AR,
            personalArabicPhrases = mapOf("كيف حالك" to 50, "كيف أخبارك" to 5),
            communityWords = listOf("كيفك"),
            hiddenArabicPhrases = setOf("كيف حالك"),
        )

        assertFalse("كيف حالك" in result)
        assertEquals("كيف أخبارك", result.first())
        assertTrue(result.indexOf("كيف أخبارك") < result.indexOf("كيفك"))
    }
}
