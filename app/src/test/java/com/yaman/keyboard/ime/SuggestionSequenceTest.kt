package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionSequenceTest {
    @Test fun arabicTypedSequenceSuggestsOnlyTheNextWordUntilItsPrefixIsEntered() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("فعلت", "كيف")
        learning.remember("ذلك", "كيف فعلت")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("ذلك", "كيف", "عام", "أنا", "كتاب", "اليوم", "بيت"),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف", language = Lang.AR)
        assertEquals("فعلت", afterHow.first())
        assertFalse("A later sentence word must not jump over its predecessor", afterHow.contains("ذلك"))

        val whileTypingNextWord = suggest(engine, learning, prefix = "ذ", beforeWord = "كيف ", language = Lang.AR)
        assertEquals("ذلك", whileTypingNextWord.first())
        assertTrue(whileTypingNextWord.all { normalizeArabicSuggestionPrefix(it).startsWith("ذ") })

        val afterDid = suggest(engine, learning, prefix = "", beforeWord = "كيف فعلت ", language = Lang.AR)
        assertEquals("ذلك", afterDid.first())
        assertTrue(afterDid.all { ' ' !in it })
    }

    @Test fun arabicCompletedSentenceWordsReturnOnlyWhenDirectlyAfterTheCurrentWord() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("سامحني", "")
        learning.remember("على", "سامحني")
        learning.remember("غلطي", "سامحني على")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("سامحني", "على", "غلطي", "أنا"),
        )

        val afterMyMistake = suggest(
            engine, learning, prefix = "", beforeWord = "سامحني على غلطي ", language = Lang.AR,
        )
        assertTrue("Earlier sentence words must not fill a context-free row", afterMyMistake.isEmpty())

        val alreadyTypedWord = suggest(
            engine, learning, prefix = "غلطي", beforeWord = "سامحني على ", language = Lang.AR,
        )
        assertFalse("A fully typed current word must not suggest itself", alreadyTypedWord.contains("غلطي"))

        learning.remember("على", "غلطي")
        val withOneRealContinuation = suggest(
            engine, learning, prefix = "", beforeWord = "سامحني على غلطي ", language = Lang.AR,
        )
        assertEquals(listOf("على"), withOneRealContinuation)
        assertFalse(withOneRealContinuation.contains("سامحني"))
        assertFalse(withOneRealContinuation.contains("غلطي"))
    }

    @Test fun skippedVisibleArabicCandidateStaysHiddenForTheCurrentWordAttempt() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("فعلت", "كيف")
        learning.remember("ذلك", "كيف فعلت")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("ذلك", "عام", "كتاب"),
        )
        val state = SuggestionAttemptSuppressionState()
        val shown = suggest(engine, learning, prefix = "ذ", beforeWord = "كيف ", language = Lang.AR)
        state.recordDisplayed(shown, Lang.AR)
        state.noteManualInput("ذ", Lang.AR)

        val afterTypingAnotherLetter = suggest(
            engine,
            learning,
            prefix = "ذ",
            beforeWord = "كيف ",
            language = Lang.AR,
            suppressed = state.suppressedCandidates(Lang.AR),
        )
        assertFalse(afterTypingAnotherLetter.contains("ذلك"))
    }

    @Test fun englishTypedSequenceUsesDirectTransitionsThenPrefixMatchedPersonalWords() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("how", "")
        learning.remember("did", "how")
        learning.remember("that", "how did")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("that", "today", "there", "the", "thing", "theme", "did", "how", "book"),
            englishNextWords = emptyMap(),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "how", language = Lang.EN)
        assertEquals("did", afterHow.first())
        assertFalse("that must not appear before did is entered", afterHow.contains("that"))

        val afterTypingT = suggest(engine, learning, prefix = "t", beforeWord = "how ", language = Lang.EN)
        assertEquals("that", afterTypingT.first())
        assertTrue(afterTypingT.all { it.startsWith("t", ignoreCase = true) })

        val afterDid = suggest(engine, learning, prefix = "", beforeWord = "how did ", language = Lang.EN)
        assertEquals("that", afterDid.first())
        assertTrue(afterDid.all { ' ' !in it })
    }

    @Test fun currentAndAlreadyTypedWordsAreNotRepeatedByGenericDictionaryFallback() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("how", "")
        learning.remember("did", "how")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("how", "did", "today", "there"),
            englishNextWords = emptyMap(),
        )

        val whileTypingHow = suggest(engine, learning, prefix = "how", beforeWord = "", language = Lang.EN)
        assertFalse(whileTypingHow.any { it.equals("how", ignoreCase = true) })

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "how ", language = Lang.EN)
        assertEquals(listOf("did"), afterHow)
        assertFalse(afterHow.any { it.equals("how", ignoreCase = true) })
    }

    private fun suggest(
        engine: SuggestionEngine,
        learning: LocalSuggestionLearningData,
        prefix: String,
        beforeWord: String,
        language: Lang,
        suppressed: Set<String> = emptySet(),
    ): List<String> = engine.suggest(
        prefix = prefix,
        beforeWord = beforeWord,
        learned = learning.words,
        enabled = true,
        learnedNextWords = learning.nextWords,
        language = language,
        learnedRecentNextWords = learning.recentNextWords,
        learnedRecentWords = learning.recentWords,
        maxSuggestions = 7,
        suppressedCandidates = suppressed,
    )
}
