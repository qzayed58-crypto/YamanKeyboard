package com.yaman.keyboard.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiTranscriptionProtocolTest {
    @Test fun requestContainsOnlyInlineAudioAndDoesNotEnableStorage() {
        val requestText = GeminiTranscriptionProtocol.requestBody(byteArrayOf(1, 2, 3))
        val request = JSONObject(requestText)
        val inputs = request.getJSONArray("input")
        val audio = inputs.getJSONObject(0)

        assertEquals("gemini-3.5-transcribe", request.getString("model"))
        assertEquals(false, request.getBoolean("store"))
        assertEquals(1, inputs.length())
        assertEquals("audio", audio.getString("type"))
        assertEquals("AQID", audio.getString("data"))
        assertEquals("audio/m4a", audio.getString("mime_type"))
        assertEquals("audio/m4a", GeminiTranscriptionClient.MIME_TYPE)
        assertFalse(requestText.contains("language_codes"))
        assertFalse(requestText.contains("tools"))
        assertFalse(requestText.contains("system_instruction"))
        assertFalse(requestText.contains("prompt"))
    }

    @Test fun onlyOutputTextIsReturnedAndBlankResponsesAreRejected() {
        assertEquals("recognized words", GeminiTranscriptionProtocol.transcript("""{"output_text":"  recognized words  "}"""))
        assertNull(GeminiTranscriptionProtocol.transcript("""{"output_text":"  "}"""))
        assertNull(GeminiTranscriptionProtocol.transcript("not json"))
    }

    @Test fun requestAndResponseErrorsStopOnSizeOrQuotaInsteadOfFallingBack() {
        assertEquals(12L * 1024L * 1024L, GeminiTranscriptionClient.MAX_AUDIO_BYTES)
        assertEquals("quota_exhausted", GeminiTranscriptionProtocol.httpError(429))
        assertEquals("quota_exhausted", GeminiTranscriptionProtocol.httpError(403, "RESOURCE_EXHAUSTED"))
        assertEquals("quota_exhausted", GeminiTranscriptionProtocol.httpError(403, "quota limit reached"))
        assertEquals("invalid_api_key", GeminiTranscriptionProtocol.httpError(403, "PERMISSION_DENIED"))
        assertEquals("file_too_large", GeminiTranscriptionProtocol.httpError(413))
    }

    @Test fun transcriptProtocolDoesNotAddConversationOrFollowupBehavior() {
        val requestText = GeminiTranscriptionProtocol.requestBody(byteArrayOf(7, 8))
        assertTrue(requestText.contains("gemini-3.5-transcribe"))
        assertFalse(requestText.contains("conversation"))
        assertFalse(requestText.contains("response_modalities"))
    }
}
