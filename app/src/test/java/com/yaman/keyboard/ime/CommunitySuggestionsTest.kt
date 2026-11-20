package com.yaman.keyboard.ime

import org.junit.Assert.*
import org.junit.Test

class CommunitySuggestionsTest {
    private val words = setOf("the", "hello", "world", "thank", "you")

    @Test fun sharingDefaultsOnAfterDisclosureAndHonorsOptOut() {
        val defaults = KeyboardPreferences()
        assertTrue(defaults.communitySharing)
        assertFalse(defaults.communityNoticeShown)
        assertFalse(CommunitySuggestions.isSharingActive(defaults.communitySharing, defaults.communityNoticeShown))
        assertTrue(CommunitySuggestions.isSharingActive(defaults.communitySharing, true))
        assertFalse(CommunitySuggestions.isSharingActive(false, true))
    }

    @Test fun englishRequiresLowercaseCommonVocabulary() {
        assertTrue(CommunitySuggestions.safeWord("hello", Lang.EN, words))
        assertFalse(CommunitySuggestions.safeWord("Hello", Lang.EN, words))
        assertFalse(CommunitySuggestions.safeWord("theremin", Lang.EN, words))
    }

    @Test fun rejectsNumbersSymbolsAndEmailContexts() {
        assertFalse(CommunitySuggestions.safeCue("hello 123", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeCue("hello! world", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeCue("me@example.com", Lang.EN, words) != null)
        assertFalse(CommunitySuggestions.safeWord("hello2", Lang.EN, words))
    }

    @Test fun contextIsAtMostTwoWordsAndOnlyWordsAreReturned() {
        assertEquals("thank you", CommunitySuggestions.safeCue("the thank you", Lang.EN, words))
        assertEquals("hello", CommunitySuggestions.safeCue("hello", Lang.EN, words))
        assertNull(CommunitySuggestions.safeCue("hello unknownword", Lang.EN, words))
    }

    @Test fun arabicAllowsOnlyArabicLetterWords() {
        assertTrue(CommunitySuggestions.safeWord("مرحبا", Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeWord("مرحبا1", Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeWord("hello", Lang.AR, emptySet()))
        assertFalse(CommunitySuggestions.safeWord("@مرحبا", Lang.AR, emptySet()))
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
