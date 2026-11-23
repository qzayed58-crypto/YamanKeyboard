package com.yaman.keyboard.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqAiProtocolTest {
    @Test fun GeminiRemainsTheDefaultAndProviderPreferenceIsIndependent() {
        assertEquals(AiAnswerProvider.GEMINI, AiAnswerProvider.fromStored(null))
        assertEquals(AiAnswerProvider.GEMINI, AiAnswerProvider.fromStored("unknown"))
        assertEquals(AiAnswerProvider.GEMINI_SEARCH, AiAnswerProvider.fromStored("gemini_search"))
        assertEquals(AiAnswerProvider.GROQ, AiAnswerProvider.fromStored("groq"))
        assertEquals("ai_answer_provider", AiAnswerProvider.PREFERENCE_KEY)
    }

    @Test fun requestUsesGroqChatCompletionsWithoutToolsOrConversationHistory() {
        val prompt = "Explain photosynthesis."
        val body = GroqAiProtocol.requestBody(prompt, AiAnswerStyle.QUICK, 50)
        val request = JSONObject(body)
        val messages = request.getJSONArray("messages")

        assertEquals("https://api.groq.com/openai/v1/chat/completions", GroqAiProtocol.ENDPOINT)
        assertEquals("openai/gpt-oss-20b", request.getString("model"))
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue(messages.getJSONObject(0).getString("content").contains("about 50 words"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals(prompt, messages.getJSONObject(1).getString("content"))
        assertEquals(false, request.getBoolean("stream"))
        assertFalse(body.contains("\"tools\""))
        assertFalse(body.contains("history"))
    }

    @Test fun responseTextReadsOpenAiCompatibleChoiceAndRejectsEmptyOrMalformedResponses() {
        assertEquals(
            "A clear answer.",
            GroqAiProtocol.responseText("""{"choices":[{"message":{"role":"assistant","content":" A clear answer. "}}]}"""),
        )
        assertEquals(null, GroqAiProtocol.responseText("{}"))
        assertEquals(null, GroqAiProtocol.responseText("not json"))
        assertEquals(null, GroqAiProtocol.responseText("""{"choices":[{"message":{"content":" "}}]}"""))
    }

    @Test fun mapsAuthModelQuotaAndServiceErrorsWithoutProviderFallback() {
        assertEquals("api_access_denied", GroqAiProtocol.httpError(401))
        assertEquals("api_access_denied", GroqAiProtocol.httpError(403))
        assertEquals("model_unavailable", GroqAiProtocol.httpError(404))
        assertEquals("request_timeout", GroqAiProtocol.httpError(504))
        assertEquals("quota_exhausted", GroqAiProtocol.httpError(429))
        assertEquals("service_unavailable", GroqAiProtocol.httpError(503))
        assertEquals("request_failed", GroqAiProtocol.httpError(400))
    }

    @Test fun rejectsInvalidPromptLengthsAndWordTargets() {
        assertFalse(runCatching { GroqAiProtocol.requestBody(" ", AiAnswerStyle.AUTO) }.isSuccess)
        assertFalse(
            runCatching {
                GroqAiProtocol.requestBody("x".repeat(GroqAiProtocol.MAX_PROMPT_CHARS + 1), AiAnswerStyle.AUTO)
            }.isSuccess,
        )
        assertFalse(runCatching { GroqAiProtocol.requestBody("hello", AiAnswerStyle.AUTO, 29) }.isSuccess)
    }
}
