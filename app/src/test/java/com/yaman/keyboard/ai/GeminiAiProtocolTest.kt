package com.yaman.keyboard.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAiProtocolTest {
    @Test fun allStylesUseTheSameModelAndSingleExplicitUserRequest() {
        val prompt = "Explain photosynthesis in simple terms."
        AiAnswerStyle.entries.forEach { style ->
            val body = GeminiAiProtocol.requestBody(prompt, style, 75)
            val request = JSONObject(body)
            val systemInstruction = request.getJSONObject("systemInstruction")
                .getJSONArray("parts").getJSONObject(0).getString("text")
            val userPrompt = request.getJSONArray("contents").getJSONObject(0)
                .getJSONArray("parts").getJSONObject(0).getString("text")

            assertEquals("gemini-3.5-flash-lite", GeminiAiProtocol.MODEL)
            assertEquals(prompt, userPrompt)
            assertTrue(systemInstruction.contains("about 75 words"))
            assertEquals(1, request.getJSONArray("contents").length())
            assertFalse(body.contains("\"tools\""))
            assertFalse(body.contains("history"))
        }
    }

    @Test fun instructionsDistinguishAutoShortAndDetailedWithoutWebSearchClaims() {
        val auto = GeminiAiProtocol.instruction(AiAnswerStyle.AUTO, 50)
        val quick = GeminiAiProtocol.instruction(AiAnswerStyle.QUICK, 50)
        val detailed = GeminiAiProtocol.instruction(AiAnswerStyle.DETAILED, 50)

        assertTrue(auto.contains("Infer the appropriate level of detail"))
        assertTrue(quick.contains("directly and concisely"))
        assertTrue(detailed.contains("fuller, well-organized answer"))
        assertTrue(detailed.contains("Do not imply that you searched the web"))
        assertTrue(detailed.contains("no search capability is provided"))
    }

    @Test fun invalidWordCountsAndOversizedPromptsAreRejected() {
        listOf(0, 29, 31, 200).forEach { count ->
            assertFalse(runCatching { GeminiAiProtocol.instruction(AiAnswerStyle.AUTO, count) }.isSuccess)
        }
        assertFalse(runCatching { GeminiAiProtocol.requestBody("   ", AiAnswerStyle.AUTO, 50) }.isSuccess)
        assertFalse(
            runCatching {
                GeminiAiProtocol.requestBody("x".repeat(GeminiAiProtocol.MAX_PROMPT_CHARS + 1), AiAnswerStyle.AUTO, 50)
            }.isSuccess,
        )
    }

    @Test fun responseTextJoinsVisibleTextPartsAndRejectsEmptyContent() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"First."},{"text":"Second."}]}}]}"""
        assertEquals("First.\nSecond.", GeminiAiProtocol.responseText(response))
        assertEquals(null, GeminiAiProtocol.responseText("{}"))
    }
}
