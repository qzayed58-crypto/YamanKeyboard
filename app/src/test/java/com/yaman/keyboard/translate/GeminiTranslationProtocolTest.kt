package com.yaman.keyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiTranslationProtocolTest {
    @Test fun promptContainsOnlyTheSentenceAndTargetLanguageInstruction() {
        val sentence = "The train arrives at noon."
        val prompt = GeminiTranslationProtocol.prompt(sentence, "Arabic")

        assertTrue(prompt.contains("into Arabic"))
        assertTrue(prompt.contains(sentence))
        assertEquals(1, Regex(Regex.escape(sentence)).findAll(prompt).count())
        assertFalse(prompt.contains("suggestion"))
        assertFalse(prompt.contains("history"))
        assertTrue(prompt.endsWith(sentence))
    }

    @Test fun generationRequestUsesSingleUserPromptWithoutToolsOrConversationHistory() {
        val sentence = "Good morning."
        val body = GeminiTranslationProtocol.requestBody(sentence, "French")

        assertTrue(body.contains("Translate the following text into French."))
        assertTrue(body.contains(sentence))
        assertFalse(body.contains("tools"))
        assertFalse(body.contains("systemInstruction"))
        assertFalse(body.contains("conversation"))
    }

    @Test fun translationOnlyResponseIsTrimmedAndRenderedOnOneLine() {
        assertEquals(
            "Bonjour, tout le monde.",
            GeminiTranslationProtocol.normalizeTranslationOnlyText("  Bonjour,\n  tout le monde.  "),
        )
        assertEquals(null, GeminiTranslationProtocol.normalizeTranslationOnlyText(" \n "))
    }

    @Test fun selectedApiKeyRequiresFreeTierAcknowledgementAndNoKeyKeepsMyMemory() {
        assertEquals(
            TranslationProvider.ACKNOWLEDGEMENT_REQUIRED,
            TranslationProviderPolicy.provider(hasSelectedValidatedKey = true, hasAcknowledgedFreeTier = false),
        )
        assertEquals(
            TranslationProvider.USER_API,
            TranslationProviderPolicy.provider(hasSelectedValidatedKey = true, hasAcknowledgedFreeTier = true),
        )
        assertEquals(
            TranslationProvider.MYMEMORY,
            TranslationProviderPolicy.provider(hasSelectedValidatedKey = false, hasAcknowledgedFreeTier = false),
        )
    }

    @Test fun quotaResponsesStopInsteadOfSelectingAnotherProvider() {
        assertEquals("quota_exhausted", GeminiTranslationProtocol.httpError(429, "rate limited"))
        assertEquals("quota_exhausted", GeminiTranslationProtocol.httpError(403, "RESOURCE_EXHAUSTED: quota exceeded"))
        assertEquals("api_access_denied", GeminiTranslationProtocol.httpError(403, "PERMISSION_DENIED"))
        assertEquals(
            TranslationProvider.USER_API,
            TranslationProviderPolicy.provider(hasSelectedValidatedKey = true, hasAcknowledgedFreeTier = true),
        )
    }
}
