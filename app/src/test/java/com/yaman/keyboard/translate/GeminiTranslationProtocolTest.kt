package com.yaman.keyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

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
        val request = JSONObject(body)
        val prompt = request.getJSONArray("contents").getJSONObject(0)
            .getJSONArray("parts").getJSONObject(0).getString("text")

        assertEquals("gemini-3.5-flash-lite", GeminiTranslationProtocol.MODEL)
        assertEquals("minimal", request.getJSONObject("generationConfig")
            .getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertTrue(prompt.contains("into French"))
        assertTrue(prompt.contains("Return only the translated text"))
        assertTrue(prompt.endsWith(sentence))
        assertEquals(1, request.getJSONArray("contents").length())
        assertFalse(body.contains("tools"))
        assertFalse(body.contains("systemInstruction"))
        assertFalse(body.contains("history"))
        assertFalse(body.contains("suggestion"))
    }

    @Test fun translationOnlyResponseIsTrimmedAndRenderedOnOneLine() {
        assertEquals(
            "Bonjour, tout le monde.",
            GeminiTranslationProtocol.normalizeTranslationOnlyText("  Bonjour,\n  tout le monde.  "),
        )
        assertEquals(null, GeminiTranslationProtocol.normalizeTranslationOnlyText(" \n "))
    }

    @Test fun selectedGeminiKeyRequiresFreeTierAcknowledgementAndNoKeyKeepsMyMemory() {
        assertEquals(
            TranslationProvider.ACKNOWLEDGEMENT_REQUIRED,
            TranslationProviderPolicy.provider(TranslationApiProvider.GEMINI, hasSelectedKey = true, hasAcknowledgedGeminiFreeTier = false),
        )
        assertEquals(
            TranslationProvider.GEMINI_API,
            TranslationProviderPolicy.provider(TranslationApiProvider.GEMINI, hasSelectedKey = true, hasAcknowledgedGeminiFreeTier = true),
        )
        assertEquals(
            TranslationProvider.MYMEMORY,
            TranslationProviderPolicy.provider(TranslationApiProvider.GEMINI, hasSelectedKey = false, hasAcknowledgedGeminiFreeTier = false),
        )
    }

    @Test fun groqIsIndependentFromGeminiAcknowledgementAndNoKeyDoesNotSelectTheOtherApiProvider() {
        assertEquals(
            TranslationProvider.GROQ_API,
            TranslationProviderPolicy.provider(TranslationApiProvider.GROQ, hasSelectedKey = true, hasAcknowledgedGeminiFreeTier = false),
        )
        assertEquals(
            TranslationProvider.MYMEMORY,
            TranslationProviderPolicy.provider(TranslationApiProvider.GROQ, hasSelectedKey = false, hasAcknowledgedGeminiFreeTier = true),
        )
    }

    @Test fun quotaResponsesStopInsteadOfSelectingAnotherProvider() {
        assertEquals("quota_exhausted", GeminiTranslationProtocol.httpError(429, "rate limited"))
        assertEquals("quota_exhausted", GeminiTranslationProtocol.httpError(403, "RESOURCE_EXHAUSTED: quota exceeded"))
        assertEquals("api_access_denied", GeminiTranslationProtocol.httpError(403, "PERMISSION_DENIED"))
        assertEquals(
            TranslationProvider.GEMINI_API,
            TranslationProviderPolicy.provider(TranslationApiProvider.GEMINI, hasSelectedKey = true, hasAcknowledgedGeminiFreeTier = true),
        )
    }
}
