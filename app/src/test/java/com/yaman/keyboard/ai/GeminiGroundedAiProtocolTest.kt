package com.yaman.keyboard.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.yaman.keyboard.voice.VoiceTranscriptionProviderPolicy

class GeminiGroundedAiProtocolTest {
    @Test fun searchIsOptionalAndUsesItsOwnPreferenceSeparateFromVoice() {
        assertEquals(AiAnswerProvider.GEMINI, AiAnswerProvider.fromStored(null))
        assertEquals(AiAnswerProvider.GEMINI, AiAnswerProvider.fromStored("unknown"))
        assertEquals(AiAnswerProvider.GEMINI_SEARCH, AiAnswerProvider.fromStored("gemini_search"))
        assertEquals(AiAnswerProvider.GROQ, AiAnswerProvider.fromStored("groq"))
        assertTrue(AiAnswerProvider.PREFERENCE_KEY != VoiceTranscriptionProviderPolicy.PREFERENCE_KEY)
    }

    @Test fun optionalModeUsesFlashLiteWithGoogleSearchAndNoConversationHistory() {
        val body = GeminiGroundedAiProtocol.requestBody("What changed today?", AiAnswerStyle.QUICK)
        val request = JSONObject(body)
        val tools = request.getJSONArray("tools")
        val contents = request.getJSONArray("contents")

        assertEquals("gemini-2.5-flash-lite", GeminiGroundedAiProtocol.MODEL)
        assertTrue(tools.getJSONObject(0).has("google_search"))
        assertEquals("What changed today?", contents.getJSONObject(0).getJSONArray("parts")
            .getJSONObject(0).getString("text"))
        assertEquals(1, contents.length())
        assertTrue(request.getJSONObject("systemInstruction").getJSONArray("parts")
            .getJSONObject(0).getString("text").contains("cite source numbers"))
        assertFalse(body.contains("history"))
    }

    @Test fun responseAddsInlineSourcesAndReturnsGoogleAttributionAndActualQueryCount() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"Answer"}]},"groundingMetadata":{"webSearchQueries":["first query","second query"],"searchEntryPoint":{"renderedContent":"<div>Google Search</div>"},"groundingChunks":[{"web":{"uri":"https://example.com/source","title":"Example"}}],"groundingSupports":[{"segment":{"startIndex":0,"endIndex":6,"text":"Answer"},"groundingChunkIndices":[0]}]}}]}"""
        val parsed = GeminiGroundedAiProtocol.response(response)

        assertEquals(2, parsed?.searchQueryCount)
        assertEquals("<div>Google Search</div>", parsed?.searchEntryPointHtml)
        assertTrue(parsed?.text.orEmpty().startsWith("Answer [1]"))
        assertTrue(parsed?.text.orEmpty().contains("[1] Example — https://example.com/source"))
    }

    @Test fun refusesMalformedOrEmptyGroundingResponses() {
        assertEquals(null, GeminiGroundedAiProtocol.response("{}"))
        assertEquals(null, GeminiGroundedAiProtocol.response("not json"))
        assertEquals(null, GeminiGroundedAiProtocol.response("""{"candidates":[{"content":{"parts":[{"text":" "}]}}]}"""))
    }

    @Test fun dailyCapAllowsExactlyFiveHundredPromptsThenStops() {
        assertTrue(AiGroundingQuotaPolicy.canReserve(0))
        assertTrue(AiGroundingQuotaPolicy.canReserve(499))
        assertFalse(AiGroundingQuotaPolicy.canReserve(500))
        assertFalse(AiGroundingQuotaPolicy.canReserve(501))
    }

    @Test fun googleQuotaAndRateErrorsStopGroundedModeButOrdinaryAccessErrorsDoNotLookLikeQuota() {
        assertEquals("quota_exhausted", GeminiGroundedAiProtocol.httpError(429, ""))
        assertEquals("quota_exhausted", GeminiGroundedAiProtocol.httpError(
            403,
            """{"error":{"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded"}}""",
        ))
        assertEquals("api_access_denied", GeminiGroundedAiProtocol.httpError(
            403,
            """{"error":{"status":"PERMISSION_DENIED","message":"API key is invalid"}}""",
        ))
        assertEquals("model_unavailable", GeminiGroundedAiProtocol.httpError(404, "{}"))
    }
}
