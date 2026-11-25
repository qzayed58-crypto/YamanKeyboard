package com.yaman.keyboard.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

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

    @Test fun autoAndDetailedModesDoNotImposeAWordCount() {
        val auto = GeminiAiProtocol.instruction(AiAnswerStyle.AUTO)
        val detailed = GeminiAiProtocol.instruction(AiAnswerStyle.DETAILED)

        assertTrue(auto.contains("Infer the appropriate level of detail"))
        assertFalse(auto.contains("Aim for about"))
        assertTrue(detailed.contains("as much space as needed"))
        assertFalse(detailed.contains("Aim for about"))
        assertTrue(detailed.contains("Do not imply that you searched the web"))
        assertTrue(detailed.contains("no search capability is provided"))
        assertEquals(1_800, JSONObject(GeminiAiProtocol.requestBody("Explain this", AiAnswerStyle.AUTO))
            .getJSONObject("generationConfig").getInt("maxOutputTokens"))
    }

    @Test fun numericLengthIsAnIndependentApproximateTarget() {
        val instruction = GeminiAiProtocol.instruction(AiAnswerStyle.AUTO, 50)
        assertTrue(instruction.contains("about 50 words"))
        assertTrue(instruction.contains("Aim for about 50 words"))
        listOf(30, 50, 75, 100, 150).forEach { count ->
            assertTrue(GeminiAiProtocol.instruction(AiAnswerStyle.AUTO, count).contains("about $count words"))
        }
    }

    @Test fun invalidWordCountsAndOversizedPromptsAreRejected() {
        listOf(0, 29, 31, 200).forEach { count ->
            assertFalse(runCatching { GeminiAiProtocol.instruction(AiAnswerStyle.AUTO, count) }.isSuccess)
        }
        assertFalse(runCatching { GeminiAiProtocol.requestBody("   ", AiAnswerStyle.AUTO) }.isSuccess)
        assertFalse(
            runCatching {
                GeminiAiProtocol.requestBody("x".repeat(GeminiAiProtocol.MAX_PROMPT_CHARS + 1), AiAnswerStyle.AUTO)
            }.isSuccess,
        )
    }

    @Test fun socketTimeoutIsReportedSeparatelyFromAConnectionFailure() {
        assertEquals("request_timeout", GeminiAiProtocol.ioError(SocketTimeoutException()))
        assertEquals("network_unavailable", GeminiAiProtocol.ioError(IOException()))
    }

    @Test fun responseTextJoinsVisibleTextPartsAndRejectsEmptyContent() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"First."},{"text":"Second."}]}}]}"""
        assertEquals("First.\nSecond.", GeminiAiProtocol.responseText(response))
        assertEquals(null, GeminiAiProtocol.responseText("{}"))
    }
}
