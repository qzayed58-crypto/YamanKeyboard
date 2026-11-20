package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiContextSuggestionsTest {
    @Test fun recognizesTypingAndNextTokenContexts() {
        assertEquals(EmojiContext(EmojiContextMode.TRIGGER, "هه"), EmojiContextSuggestions.context("هه", Lang.AR))
        assertEquals(EmojiContext(EmojiContextMode.TRIGGER, "مض"), EmojiContextSuggestions.context("أنت مض", Lang.AR))
        assertEquals(EmojiContext(EmojiContextMode.NEXT, "هذا مضحك"), EmojiContextSuggestions.context("هذا مضحك ", Lang.AR))
        assertEquals(EmojiContext(EmojiContextMode.NEXT, "thank you"), EmojiContextSuggestions.context("thank you ", Lang.EN))
    }

    @Test fun examplesSuggestRelevantLaughEmojisInBothModes() {
        val laugh = listOf("😂", "🤣")
        assertEquals(laugh, EmojiContextSuggestions.suggest(EmojiContext(EmojiContextMode.TRIGGER, "هه"), Lang.AR, emptyMap()))
        assertEquals(laugh, EmojiContextSuggestions.suggest(EmojiContext(EmojiContextMode.TRIGGER, "مض"), Lang.AR, emptyMap()))
        assertEquals(laugh, EmojiContextSuggestions.suggest(EmojiContext(EmojiContextMode.NEXT, "مضحك"), Lang.AR, emptyMap()))
        assertEquals(laugh, EmojiContextSuggestions.suggest(EmojiContext(EmojiContextMode.TRIGGER, "ha"), Lang.EN, emptyMap()))
    }

    @Test fun localLearningOutranksCommunityAndBundledExamples() {
        val context = EmojiContext(EmojiContextMode.TRIGGER, "هه")
        val learned = mapOf("trigger|هه" to mapOf("😹" to 4))
        val result = EmojiContextSuggestions.suggest(context, Lang.AR, learned, listOf("😢"))
        assertEquals("😹", result.first())
        assertTrue(result.contains("😢"))
    }

    @Test fun learnsPrefixVariantsWithoutShowingBroadOneLetterMatches() {
        val learned = mapOf("trigger|مضحك" to mapOf("😂" to 2))
        assertEquals("😂", EmojiContextSuggestions.suggest(EmojiContext(EmojiContextMode.TRIGGER, "مض"), Lang.AR, learned).first())
        assertNull(EmojiContextSuggestions.context("م", Lang.AR))
    }

    @Test fun refusesNumbersEmailSymbolsAndMixedScriptContexts() {
        listOf("hello 123", "name@example.com", "مض2", "hello! ").forEach { assertNull(EmojiContextSuggestions.context(it, if (it.startsWith("م")) Lang.AR else Lang.EN)) }
        assertNull(EmojiContextSuggestions.context("funny عربي ", Lang.EN))
    }

    @Test fun communityCueGateKeepsOnlyEligibleLanguageWords() {
        val english = setOf("haha", "thank", "you")
        assertTrue(CommunitySuggestions.safeEmojiCue("haha", EmojiContextMode.TRIGGER, Lang.EN, english))
        assertTrue(CommunitySuggestions.safeEmojiCue("ha", EmojiContextMode.TRIGGER, Lang.EN, english))
        assertFalse(CommunitySuggestions.safeEmojiCue("zz", EmojiContextMode.TRIGGER, Lang.EN, english))
        assertTrue(CommunitySuggestions.safeEmojiCue("thank you", EmojiContextMode.NEXT, Lang.EN, english))
        assertFalse(CommunitySuggestions.safeEmojiCue("name@example.com", EmojiContextMode.TRIGGER, Lang.EN, english))
        assertFalse(CommunitySuggestions.safeEmojiCue("123", EmojiContextMode.TRIGGER, Lang.EN, english))
        assertTrue(CommunitySuggestions.safeEmojiCue("مضحك", EmojiContextMode.NEXT, Lang.AR, emptySet(), setOf("محمد")))
    }

    @Test fun validatesOneEmojiOrOneJoinedEmojiAndRejectsPlainTextSymbolsAndSequences() {
        assertTrue(EmojiContextSuggestions.isEligibleEmoji("😂"))
        assertTrue(EmojiContextSuggestions.isEligibleEmoji("👨‍👩‍👧‍👦"))
        assertTrue(EmojiContextSuggestions.isEligibleEmoji("🇸🇦"))
        assertTrue(EmojiContextSuggestions.isEligibleEmoji("1️⃣"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("1"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("👍🏻"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("123"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("@😂"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("😂😂"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("A"))
        assertFalse(EmojiContextSuggestions.isEligibleEmoji("∑"))
    }
}
