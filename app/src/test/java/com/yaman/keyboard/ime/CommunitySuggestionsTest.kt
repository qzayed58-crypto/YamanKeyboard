package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunitySuggestionsTest {
    @Test fun sharingIsPermanentlyOffRegardlessOfStoredConsent() {
        val defaults = KeyboardPreferences()
        assertFalse(defaults.communitySharing)
        assertFalse(defaults.communityNoticeShown)
        assertFalse(CommunitySuggestions.isSharingActive(defaults.communitySharing, defaults.communityNoticeShown))
        assertFalse(CommunitySuggestions.isSharingActive(true, true))
    }

    @Test fun personalTransitionsRemainAvailableOnDevice() {
        val engine = SuggestionEngine.defaultForTests()
        val result = engine.suggest(
            prefix = "",
            beforeWord = "thank you",
            learnedNextWords = mapOf("thank you" to mapOf("personally" to 3)),
            language = Lang.EN,
        )
        assertEquals("personally", result.first())
    }

    @Test fun passwordInputIsRecognizedAsSensitiveByExistingLocalPolicy() {
        assertTrue(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertFalse(isSensitiveInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_NORMAL))
    }
}
