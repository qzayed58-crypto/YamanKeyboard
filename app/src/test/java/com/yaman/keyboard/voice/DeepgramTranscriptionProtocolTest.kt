package com.yaman.keyboard.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepgramTranscriptionProtocolTest {
    @Test fun endpointTargetsNova3WithSmartFormatAndLanguageDetection() {
        assertTrue(DeepgramTranscriptionProtocol.ENDPOINT.startsWith("https://api.deepgram.com/v1/listen?"))
        assertTrue(DeepgramTranscriptionProtocol.ENDPOINT.contains("model=nova-3"))
        assertTrue(DeepgramTranscriptionProtocol.ENDPOINT.contains("smart_format=true"))
        assertTrue(DeepgramTranscriptionProtocol.ENDPOINT.contains("detect_language=true"))
    }

    @Test fun extractsTranscriptFromDeepgramResponse() {
        val json = """{"results":{"channels":[{"alternatives":[{"transcript":"  مرحبا بالعالم  "}]}]}}"""
        assertEquals("مرحبا بالعالم", DeepgramTranscriptionProtocol.transcript(json))
        assertNull(DeepgramTranscriptionProtocol.transcript("""{"results":{"channels":[]}}"""))
        assertNull(DeepgramTranscriptionProtocol.transcript("""{"results":{"channels":[{"alternatives":[{"transcript":"  "}]}]}}"""))
        assertNull(DeepgramTranscriptionProtocol.transcript("invalid"))
    }

    @Test fun mapsHttpErrorsClearly() {
        assertEquals("quota_exhausted", DeepgramTranscriptionProtocol.httpError(402))
        assertEquals("quota_exhausted", DeepgramTranscriptionProtocol.httpError(429))
        assertEquals("quota_exhausted", DeepgramTranscriptionProtocol.httpError(403, "insufficient credits"))
        assertEquals("invalid_api_key", DeepgramTranscriptionProtocol.httpError(401))
        assertEquals("invalid_api_key", DeepgramTranscriptionProtocol.httpError(403, "invalid credentials"))
        assertEquals("file_too_large", DeepgramTranscriptionProtocol.httpError(413))
        assertEquals("request_rejected", DeepgramTranscriptionProtocol.httpError(415))
        assertEquals("service_unavailable", DeepgramTranscriptionProtocol.httpError(503))
    }
}
