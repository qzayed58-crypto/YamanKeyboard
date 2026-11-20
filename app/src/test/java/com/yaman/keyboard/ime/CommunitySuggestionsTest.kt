package com.yaman.keyboard.ime

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CommunitySuggestionsTest {
    private val words = setOf("the", "hello", "world", "thank", "you", "may")
    private val englishNames = setOf("alice", "may")
    private val arabicNames = setOf("محمد", "احمد", "نور")

    @Test fun sharingDefaultsOnAfterDisclosureAndHonorsOptOut() {
        val defaults = KeyboardPreferences()
        assertTrue(defaults.communitySharing)
        assertFalse(defaults.communityNoticeShown)
        assertFalse(CommunitySuggestions.isSharingActive(defaults.communitySharing, defaults.communityNoticeShown))
        assertTrue(CommunitySuggestions.isSharingActive(defaults.communitySharing, true))
        assertFalse(CommunitySuggestions.isSharingActive(false, true))
    }

    @Test fun englishRequiresLowercaseDictionaryWordsAndKeepsKnownNamesLocal() {
        assertTrue(CommunitySuggestions.safeWord("hello", Lang.EN, words, englishNames))
        assertFalse(CommunitySuggestions.safeWord("Hello", Lang.EN, words, englishNames))
        assertFalse(CommunitySuggestions.safeWord("theremin", Lang.EN, words, englishNames))
        assertFalse(CommunitySuggestions.safeWord("may", Lang.EN, words, englishNames))
        assertFalse(CommunitySuggestions.safeWord("alice", Lang.EN, words + "alice", englishNames))
    }

    @Test fun rejectsNumbersSymbolsAndEmailContexts() {
        assertFalse(CommunitySuggestions.safeCue("hello 123", Lang.EN, words, englishNames) != null)
        assertFalse(CommunitySuggestions.safeCue("hello! world", Lang.EN, words, englishNames) != null)
        assertFalse(CommunitySuggestions.safeCue("me@example.com", Lang.EN, words, englishNames) != null)
        assertFalse(CommunitySuggestions.safeWord("hello2", Lang.EN, words, englishNames))
    }

    @Test fun englishContextHasNoWordCountCapWithinTheRequestSizeLimit() {
        val manyWords = List(80) { "hello" }.joinToString(" ")
        assertTrue(CommunitySuggestions.safeContext(manyWords, Lang.EN, words, englishNames))
        assertEquals(manyWords, CommunitySuggestions.safeCue(manyWords, Lang.EN, words, englishNames))
    }

    @Test fun arabicContextKeepsAtMostTenArabicWordsAndRejectsNames() {
        val tenWords = List(10) { "مرحبا" }.joinToString(" ")
        val elevenWords = List(11) { "مرحبا" }.joinToString(" ")
        assertTrue(CommunitySuggestions.safeContext(tenWords, Lang.AR, emptySet(), arabicNames))
        assertFalse(CommunitySuggestions.safeContext(elevenWords, Lang.AR, emptySet(), arabicNames))
        assertEquals(10, CommunitySuggestions.safeCue(elevenWords, Lang.AR, emptySet(), arabicNames)?.split(' ')?.size)
        assertTrue(CommunitySuggestions.safeWord("مرحبا", Lang.AR, emptySet(), arabicNames))
        assertFalse(CommunitySuggestions.safeWord("محمد", Lang.AR, emptySet(), arabicNames))
        assertFalse(CommunitySuggestions.safeWord("احمد", Lang.AR, emptySet(), arabicNames))
        assertNull(CommunitySuggestions.safeCue("أنا محمد", Lang.AR, emptySet(), arabicNames))
    }

    @Test fun arabicTokensRejectDigitsSymbolsAndEnglish() {
        assertFalse(CommunitySuggestions.safeWord("مرحبا1", Lang.AR, emptySet(), arabicNames))
        assertFalse(CommunitySuggestions.safeWord("hello", Lang.AR, emptySet(), arabicNames))
        assertFalse(CommunitySuggestions.safeWord("@مرحبا", Lang.AR, emptySet(), arabicNames))
    }

    @Test fun batchSizingUsesUtf8BytesAndKeepsRequestsBelowTheSafeLimit() {
        val items = JSONArray()
        val normal = JSONObject().put("context", "hello").put("next", "world").put("count", 1)
        assertTrue(CommunitySuggestions.fitsBatch("contribute", "en", items, normal))
        val oversized = JSONObject().put("context", "hello ".repeat(2500)).put("next", "world").put("count", 1)
        assertFalse(CommunitySuggestions.fitsBatch("contribute", "en", items, oversized))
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
