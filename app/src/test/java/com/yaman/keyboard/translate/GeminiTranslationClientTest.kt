package com.yaman.keyboard.translate

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class GeminiTranslationClientTest {
    @Test fun requestAndResponseParsingRunOffTheCallingThreadAndSendOnlyTheTranslationPrompt() {
        val networkThread = AtomicReference<String>()
        val completionThread = AtomicReference<String>()
        val requestBody = AtomicReference<String>()
        val completion = CountDownLatch(1)
        val translated = AtomicReference<String?>()
        val client = GeminiTranslationClient(
            connectionOpener = { rawUrl ->
                networkThread.set(Thread.currentThread().name)
                StubHttpURLConnection(
                    URL(rawUrl),
                    statusCode = 200,
                    responseBody = translationResponse("مرحبا"),
                    onRequestBody = requestBody::set,
                )
            },
            requestTimeoutMillis = 2_000,
        )
        try {
            val callingThread = Thread.currentThread().name
            client.translate(
                key = "test-key-not-real",
                text = "Good morning.",
                targetLanguage = "Arabic",
                onStatus = { },
                onComplete = { text, _ ->
                    completionThread.set(Thread.currentThread().name)
                    translated.set(text)
                    completion.countDown()
                },
            )

            assertTrue("translation callback should finish", completion.await(2, TimeUnit.SECONDS))
            assertEquals("مرحبا", translated.get())
            assertTrue(networkThread.get().startsWith("yaman-gemini-translation"))
            assertTrue(completionThread.get().startsWith("yaman-gemini-translation"))
            assertTrue(completionThread.get() != callingThread)

            val payload = JSONObject(requestBody.get())
            val prompt = payload.getJSONArray("contents").getJSONObject(0)
                .getJSONArray("parts").getJSONObject(0).getString("text")
            assertTrue(prompt.contains("into Arabic"))
            assertTrue(prompt.endsWith("Good morning."))
            assertFalse(prompt.contains("history"))
            assertFalse(prompt.contains("suggestion"))
            assertFalse(payload.has("tools"))
        } finally {
            client.close()
        }
    }

    @Test fun translationCompletesWhileKeyValidationIsStillBlocked() {
        val validationEntered = CountDownLatch(1)
        val releaseValidation = CountDownLatch(1)
        val validationCompleted = CountDownLatch(1)
        val translationCompleted = CountDownLatch(1)
        val validationResult = AtomicReference<Boolean>()
        val translationResult = AtomicReference<String?>()
        val client = GeminiTranslationClient(
            connectionOpener = { rawUrl ->
                if (rawUrl.endsWith(":generateContent")) {
                    StubHttpURLConnection(URL(rawUrl), 200, translationResponse("Bonjour"))
                } else {
                    StubHttpURLConnection(
                        URL(rawUrl),
                        200,
                        "{\"supportedGenerationMethods\":[\"generateContent\"]}",
                        responseCodeEntered = validationEntered,
                        responseCodeGate = releaseValidation,
                    )
                }
            },
            requestTimeoutMillis = 2_000,
        )
        try {
            client.validateKey("test-key-not-real") { valid, _ ->
                validationResult.set(valid)
                validationCompleted.countDown()
            }
            assertTrue("validation should reach its deliberately blocked response", validationEntered.await(1, TimeUnit.SECONDS))

            client.translate(
                key = "test-key-not-real",
                text = "Good morning.",
                targetLanguage = "French",
                onStatus = { },
                onComplete = { text, _ ->
                    translationResult.set(text)
                    translationCompleted.countDown()
                },
            )

            assertTrue("translation must not queue behind validation", translationCompleted.await(1, TimeUnit.SECONDS))
            assertEquals("Bonjour", translationResult.get())
            assertFalse("validation must remain blocked until explicitly released", validationCompleted.await(50, TimeUnit.MILLISECONDS))

            releaseValidation.countDown()
            assertTrue(validationCompleted.await(1, TimeUnit.SECONDS))
            assertEquals(true, validationResult.get())
        } finally {
            releaseValidation.countDown()
            client.close()
        }
    }

    @Test fun requestDeadlineCompletesOnceEvenWhenTheWorkerReturnsLater() {
        val responseCodeEntered = CountDownLatch(1)
        val releaseResponseCode = CountDownLatch(1)
        val responseCodeReturned = CountDownLatch(1)
        val completion = CountDownLatch(1)
        val callbackCount = AtomicInteger()
        val completionError = AtomicReference<String?>()
        val client = GeminiTranslationClient(
            connectionOpener = { rawUrl ->
                StubHttpURLConnection(
                    URL(rawUrl),
                    200,
                    translationResponse("Hola"),
                    responseCodeEntered = responseCodeEntered,
                    responseCodeGate = releaseResponseCode,
                    afterResponseCode = responseCodeReturned,
                )
            },
            requestTimeoutMillis = 250,
        )
        try {
            client.translate(
                key = "test-key-not-real",
                text = "Hello.",
                targetLanguage = "Spanish",
                onStatus = { },
                onComplete = { _, error ->
                    callbackCount.incrementAndGet()
                    completionError.set(error)
                    completion.countDown()
                },
            )

            assertTrue("fake request should reach the blocked response", responseCodeEntered.await(1, TimeUnit.SECONDS))
            assertTrue("deadline should complete the request", completion.await(2, TimeUnit.SECONDS))
            assertEquals("request_timeout", completionError.get())
            assertEquals(1, callbackCount.get())

            releaseResponseCode.countDown()
            assertTrue(responseCodeReturned.await(1, TimeUnit.SECONDS))
            Thread.sleep(100)
            assertEquals("late worker result must not trigger a second callback", 1, callbackCount.get())
        } finally {
            releaseResponseCode.countDown()
            client.close()
        }
    }

    private fun translationResponse(text: String): String = JSONObject()
        .put("candidates", org.json.JSONArray().put(
            JSONObject().put("content", JSONObject().put(
                "parts", org.json.JSONArray().put(JSONObject().put("text", text)),
            )),
        )).toString()

    private class StubHttpURLConnection(
        url: URL,
        private val statusCode: Int,
        private val responseBody: String,
        private val responseCodeEntered: CountDownLatch? = null,
        private val responseCodeGate: CountDownLatch? = null,
        private val afterResponseCode: CountDownLatch? = null,
        private val onRequestBody: ((String) -> Unit)? = null,
    ) : HttpURLConnection(url) {
        private val requestBytes = object : ByteArrayOutputStream() {
            override fun close() {
                super.close()
                onRequestBody?.invoke(String(toByteArray(), StandardCharsets.UTF_8))
            }
        }

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int {
            responseCodeEntered?.countDown()
            if (responseCodeGate != null && !responseCodeGate.await(5, TimeUnit.SECONDS)) {
                throw IOException("test response gate timed out")
            }
            afterResponseCode?.countDown()
            return statusCode
        }

        override fun getInputStream(): InputStream = ByteArrayInputStream(responseBody.toByteArray(StandardCharsets.UTF_8))

        override fun getErrorStream(): InputStream? = if (statusCode >= 400) {
            ByteArrayInputStream(responseBody.toByteArray(StandardCharsets.UTF_8))
        } else {
            null
        }

        override fun getOutputStream(): OutputStream = requestBytes
    }
}
