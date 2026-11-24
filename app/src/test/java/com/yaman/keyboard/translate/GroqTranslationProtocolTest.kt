package com.yaman.keyboard.translate

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GroqTranslationProtocolTest {
    @Test fun requestContainsOnlySelectedModelAndTranslationText() {
        val body = JSONObject(GroqTranslationProtocol.requestBody("Good morning.", "Arabic"))
        val messages = body.getJSONArray("messages")

        assertEquals("openai/gpt-oss-20b", body.getString("model"))
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue(messages.getJSONObject(0).getString("content").contains("into Arabic"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("Good morning.", messages.getJSONObject(1).getString("content"))
        assertFalse(body.has("tools"))
        assertFalse(body.has("history"))
        assertFalse(body.has("suggestions"))
    }

    @Test fun keyValidationAndTranslationUseOnlyGroqEndpointsAndReturnTranslation() {
        val modelList = """{"data":[{"id":"openai/gpt-oss-20b"}]}"""
        val response = """{"choices":[{"message":{"content":"Hola."}}]}"""
        val opened = mutableListOf<FakeConnection>()
        val client = GroqTranslationClient(connectionOpener = { endpoint ->
            val connection = when (endpoint) {
                GroqTranslationProtocol.MODELS_ENDPOINT -> FakeConnection(endpoint, 200, modelList)
                GroqTranslationProtocol.ENDPOINT -> FakeConnection(endpoint, 200, response)
                else -> error("Unexpected endpoint: $endpoint")
            }
            synchronized(opened) { opened += connection }
            connection
        })
        try {
            val validated = CountDownLatch(1)
            var isValid = false
            var validationError: String? = "unset"
            client.validateKey("gsk-test-key") { valid, error ->
                isValid = valid
                validationError = error
                validated.countDown()
            }
            assertTrue("Groq key validation should complete", validated.await(5, TimeUnit.SECONDS))
            assertTrue(isValid)
            assertNull(validationError)

            val translatedLatch = CountDownLatch(1)
            var translated: String? = null
            var translationError: String? = "unset"
            client.translate(
                key = "gsk-test-key",
                text = "Hello.",
                targetLanguage = "Spanish",
                onStatus = {},
                onComplete = { result, error ->
                    translated = result
                    translationError = error
                    translatedLatch.countDown()
                },
            )
            assertTrue("Groq translation should complete", translatedLatch.await(5, TimeUnit.SECONDS))
            assertEquals("Hola.", translated)
            assertNull(translationError)
            val requests = synchronized(opened) { opened.toList() }
            assertEquals(
                listOf(GroqTranslationProtocol.MODELS_ENDPOINT, GroqTranslationProtocol.ENDPOINT),
                requests.map { it.url.toString() },
            )
            assertTrue(requests.all { it.getRequestProperty("Authorization") == "Bearer gsk-test-key" })
            assertEquals("openai/gpt-oss-20b", JSONObject(requests[1].requestBody()).getString("model"))
        } finally {
            client.close()
        }
    }

    @Test fun unavailableGroqModelAndQuotaAreErrorsRatherThanFallbacks() {
        assertFalse(GroqTranslationProtocol.supportsTranslation("""{"data":[{"id":"other/model"}]}"""))
        assertEquals("quota_exhausted", GroqTranslationProtocol.httpError(429))
        assertEquals("api_access_denied", GroqTranslationProtocol.httpError(401))
        assertEquals(null, GroqTranslationProtocol.responseText("""{"choices":[]}"""))
    }

    private class FakeConnection(
        endpoint: String,
        private val status: Int,
        private val body: String,
    ) : HttpURLConnection(URL(endpoint)) {
        private val capturedRequest = ByteArrayOutputStream()

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = status
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        override fun getOutputStream(): ByteArrayOutputStream = capturedRequest

        fun requestBody(): String = capturedRequest.toString(Charsets.UTF_8.name())
    }
}
