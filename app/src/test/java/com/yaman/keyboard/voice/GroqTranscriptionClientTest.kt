package com.yaman.keyboard.voice

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqTranscriptionClientTest {
    @Test fun sendsTheWholeAudioAsTranscriptionOnlyAndLeavesLanguageUndetected() {
        val server = FakeHttpServer(200, "{\"text\":\"  recognized words  \"}")
        val audio = File.createTempFile("yaman-groq-test", ".m4a")
        try {
            audio.writeBytes("complete local test recording".toByteArray(Charsets.UTF_8))
            val client = GroqTranscriptionClient(server.url("/transcriptions"))
            assertEquals("recognized words", client.transcribe(audio, "unit-test-key"))

            assertEquals(1, server.requestCount.get())
            assertTrue(server.headers.contains("Authorization: Bearer unit-test-key", ignoreCase = true))
            assertTrue(server.headers.contains("multipart/form-data", ignoreCase = true))
            assertTrue(server.body.contains("whisper-large-v3-turbo"))
            assertTrue(server.body.contains("name=\"response_format\""))
            assertTrue(server.body.contains("name=\"file\"; filename=\"audio.m4a\""))
            assertTrue(server.body.contains("complete local test recording"))
            assertFalse("Language is intentionally omitted for automatic detection", server.body.contains("name=\"language\""))
            assertFalse(server.body.contains("chat/completions"))
        } finally {
            audio.delete()
            server.close()
        }
    }

    @Test fun groqTranscriptionCancellationThresholdIsFiveSeconds() {
        assertEquals(5_000L, GroqTranscriptionClient.REQUEST_TIMEOUT_MS)
    }

    @Test fun quotaResponseStopsAfterOneRequestWithoutRetry() {
        val server = FakeHttpServer(429, "rate limited")
        val audio = File.createTempFile("yaman-groq-quota", ".m4a")
        try {
            audio.writeBytes("audio".toByteArray(Charsets.UTF_8))
            val client = GroqTranscriptionClient(server.url("/transcriptions"))
            val exception = try {
                client.transcribe(audio, "unit-test-key")
                error("Expected quota to stop transcription")
            } catch (error: GroqTranscriptionException) {
                error
            }
            assertEquals("quota_exhausted", exception.code)
            assertEquals(1, server.requestCount.get())
        } finally {
            audio.delete()
            server.close()
        }
    }

    @Test fun cancellationDisconnectsAnInFlightRequestAndRejectsItsLateTranscript() {
        val server = FakeHttpServer(200, "{\"text\":\"late transcript\"}", responseDelayMs = 5_000)
        val audio = File.createTempFile("yaman-groq-cancel", ".m4a")
        val executor = Executors.newSingleThreadExecutor()
        try {
            audio.writeBytes("audio".toByteArray(Charsets.UTF_8))
            val cancellation = GroqTranscriptionCancellation()
            val result = executor.submit<String> {
                try {
                    GroqTranscriptionClient(server.url("/transcriptions")).transcribe(audio, "unit-test-key", cancellation)
                } catch (error: GroqTranscriptionException) {
                    error.code
                }
            }
            assertTrue("The request should reach the test server", server.requestReceived.await(2, TimeUnit.SECONDS))
            cancellation.cancel()
            assertEquals("cancelled", result.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
            audio.delete()
            server.close()
        }
    }

    @Test fun audioAboveGroqLimitIsRejectedBeforeAnyUpload() {
        val server = FakeHttpServer(500, "not expected")
        val audio = File.createTempFile("yaman-groq-large", ".m4a")
        try {
            java.io.RandomAccessFile(audio, "rw").use { it.setLength(GroqTranscriptionClient.MAX_AUDIO_BYTES + 1) }
            val client = GroqTranscriptionClient(server.url("/transcriptions"))
            val exception = try {
                client.transcribe(audio, "unit-test-key")
                error("Expected the file-size limit to stop transcription")
            } catch (error: GroqTranscriptionException) {
                error
            }
            assertEquals("file_too_large", exception.code)
            assertEquals(0, server.requestCount.get())
        } finally {
            audio.delete()
            server.close()
        }
    }

    private class FakeHttpServer(
        status: Int,
        private val response: String,
        private val responseDelayMs: Long = 0,
    ) : Closeable {
        private val socket = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val requestCount = AtomicInteger()
        val requestReceived = CountDownLatch(1)
        @Volatile var headers: String = ""
            private set
        @Volatile var body: String = ""
            private set
        private val thread = Thread({ acceptOne(status) }, "yaman-test-http-server").apply {
            isDaemon = true
            start()
        }

        fun url(path: String): URL = URL("http://127.0.0.1:${socket.localPort}$path")

        private fun acceptOne(status: Int) {
            try {
                socket.accept().use { client ->
                    requestCount.incrementAndGet()
                    val input = client.getInputStream()
                    val headerBytes = ByteArrayOutputStream()
                    var previous = 0
                    var current: Int
                    while (true) {
                        current = input.read()
                        if (current < 0) break
                        headerBytes.write(current)
                        if (previous == '\r'.code && current == '\n'.code && headerBytes.size() >= 4) {
                            val bytes = headerBytes.toByteArray()
                            val size = bytes.size
                            if (bytes[size - 4] == '\r'.code.toByte() && bytes[size - 3] == '\n'.code.toByte() &&
                                bytes[size - 2] == '\r'.code.toByte() && bytes[size - 1] == '\n'.code.toByte()) break
                        }
                        previous = current
                    }
                    headers = headerBytes.toByteArray().toString(Charsets.ISO_8859_1)
                    val length = headers.lineSequence().firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                    val requestBody = ByteArray(length)
                    var offset = 0
                    while (offset < length) {
                        val count = input.read(requestBody, offset, length - offset)
                        if (count < 0) break
                        offset += count
                    }
                    body = requestBody.copyOf(offset).toString(Charsets.ISO_8859_1)
                    requestReceived.countDown()
                    if (responseDelayMs > 0) Thread.sleep(responseDelayMs)
                    val responseBytes = response.toByteArray(Charsets.UTF_8)
                    val reason = when (status) {
                        200 -> "OK"
                        429 -> "Too Many Requests"
                        else -> "Error"
                    }
                    client.getOutputStream().apply {
                        write("HTTP/1.1 $status $reason\r\nContent-Type: application/json\r\nContent-Length: ${responseBytes.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                        write(responseBytes)
                        flush()
                    }
                }
            } catch (_: Exception) {
                // The oversized-file test deliberately sends no request; closing the server ends accept().
            }
        }

        override fun close() {
            runCatching { socket.close() }
            thread.interrupt()
            runCatching { thread.join(1_000) }
        }
    }
}
