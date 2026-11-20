package com.yaman.keyboard.ime

import org.junit.Assert.*
import org.junit.Test

class CommunitySuggestionsTest {
    private val words = setOf("the", "hello", "world", "thank", "you", "may")

    @Test fun sharingDefaultsOnAfterDisclosureAndHonorsOptOut() {
        val defaults = KeyboardPreferences()
        assertTrue(defaults.communitySharing)
        assertFalse(defaults.communityNoticeShown)
        assertFalse(CommunitySuggestions.isSharingActive(defaults.communitySharing, defaults.communityNoticeShown))
        assertTrue(CommunitySuggestions.isSharingActive(defaults.communitySharing, true))
        assertFalse(CommunitySuggestions.isSharingActive(false, true))
    }

    @Test fun englishRequiresLowercaseDictionaryWordsAndAcceptsMayFromDictionary() {
        assertTrue(CommunitySuggestions.safeWord("hello", Lang.EN, words))
        assertFalse(CommunitySuggestions.safeWord("Hello", Lang.EN, words))
        assertFalse(CommunitySuggestions.safeWord("theremin", Lang.EN, words))
        assertTrue(CommunitySuggestions.safeWord("may", Lang.EN, words))
        assertFalse(CommunitySuggestions.safeWord("alice", Lang.EN, words))
    }

    @Test fun rejectsNumbersSymbolsAndEmailContexts() {
        assertFalse(CommunitySuggestions.safeCue("hello 123", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeCue("hello! world", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeCue("me@example.com", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeWord("hello2", Lang.EN, words))
    }

    @Test fun englishContextHasNoWordCountCapWithinTheRequestSizeLimit() {
        val manyWords = List(80) { "hello" }.joinToString(" ")
        assertTrue(CommunitySuggestions.safeContext(manyWords, Lang.EN, words))
        assertEquals(manyWords, CommunitySuggestions.safeCue(manyWords, Lang.EN, words))
    }

    @Test fun arabicContextKeepsAtMostTenWordsAndDoesNotRejectNames() {
        val tenWords = List(10) { "مرحبا" }.joinToString(" ")
        val elevenWords = List(11) { "مرحبا" }.joinToString(" ")
        assertTrue(CommunitySuggestions.safeContext(tenWords, Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeContext(elevenWords, Lang.AR, emptySet()))
        assertEquals(10, CommunitySuggestions.safeCue(elevenWords, Lang.AR, emptySet())?.split(' ')?.size)
        assertTrue(CommunitySuggestions.safeWord("مرحبا", Lang.AR, emptySet()))
        assertTrue(CommunitySuggestions.safeWord("محمد", Lang.AR, emptySet()))
        assertTrue(CommunitySuggestions.safeWord("احمد", Lang.AR, emptySet()))
        assertEquals("أنا محمد", CommunitySuggestions.safeCue("أنا محمد", Lang.AR, emptySet()))
    }

    @Test fun arabicTokensRejectDigitsSymbolsAndEnglish() {
        assertFalse(CommunitySuggestions.safeWord("مرحبا1", Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeWord("hello", Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeWord("@مرحبا", Lang.AR, emptySet()))
    }

    @Test fun batchSizingUsesUtf8BytesAndKeepsRequestsBelowTheSafeLimit() {
        val normal = "{\"context\":\"hello\",\"next\":\"world\",\"count\":1}"
        assertTrue(CommunitySuggestions.fitsBatchPayload("contribute", "en", emptyList(), normal))
        val oversized = "{\"context\":\"${"مرحبا".repeat(2200)}\",\"next\":\"world\",\"count\":1}"
        assertFalse(CommunitySuggestions.fitsBatchPayload("contribute", "en", emptyList(), oversized))
        // The framing for action="a", language="e" makes the JSON item add 40 bytes total; exactly 12 KiB passes, one byte over fails.
        val exactLimitItem = "\"${"x".repeat(12 * 1024 - 40)}\""
        assertTrue(CommunitySuggestions.fitsBatchPayload("a", "e", emptyList(), exactLimitItem))
        val oneByteOverItem = "\"${"x".repeat(12 * 1024 - 39)}\""
        assertFalse(CommunitySuggestions.fitsBatchPayload("a", "e", emptyList(), oneByteOverItem))
    }

    @Test fun passwordInputIsRecognizedAsSensitiveByExistingPolicy() {
        assertTrue(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertFalse(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_NORMAL))
    }

    @Test fun personalTransitionsThenCommunityThenDictionaryPriority() {
        val engine = SuggestionEngine.defaultForTests()
        val result = engine.suggest(
            prefix = "",
            beforeWord = "thank you",
            learnedNextWords = mapOf("thank you" to mapOf("personally" to 3)),
            language = Lang.EN,
            communityWords = listOf("community", "for"),
        )
        assertEquals("personally", result.first())
        assertTrue(result.indexOf("community") < result.indexOf("for"))
    }
}
