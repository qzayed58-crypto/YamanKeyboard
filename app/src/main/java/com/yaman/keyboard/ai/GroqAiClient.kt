package com.yaman.keyboard.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Wire-format helpers for Groq's OpenAI-compatible chat-completions API. */
internal object GroqAiProtocol {
    const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    const val MODEL = "openai/gpt-oss-20b"
    const val MAX_PROMPT_CHARS = 8_000
    private val WORD_LIMITS = setOf(30, 50, 75, 100, 150)

    fun requestBody(userRequest: String, style: AiAnswerStyle, targetWordCount: Int? = null): String {
        require(userRequest.isNotBlank())
        require(userRequest.length <= MAX_PROMPT_CHARS)
        require(targetWordCount == null || targetWordCount in WORD_LIMITS)
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", GeminiAiProtocol.instruction(style, targetWordCount)))
            .put(JSONObject().put("role", "user").put("content", userRequest.trim()))
        val styleMultiplier = when (style) {
            AiAnswerStyle.QUICK -> 1.0
            AiAnswerStyle.AUTO -> 1.5
            AiAnswerStyle.DETAILED -> 2.5
        }
        val maxCompletionTokens = targetWordCount?.let {
            (it * 2.3 * styleMultiplier).toInt().coerceIn(128, 1_800)
        } ?: 1_800
        return JSONObject()
            .put("model", MODEL)
            .put("messages", messages)
            .put("temperature", 0.35)
            .put("max_completion_tokens", maxCompletionTokens)
            .put("stream", false)
            .toString()
    }

    fun responseText(responseJson: String): String? = runCatching {
        val choices = JSONObject(responseJson).optJSONArray("choices") ?: return null
        val text = choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")?.trim().orEmpty()
        text.takeIf(String::isNotBlank)
    }.getOrNull()

    fun httpError(status: Int): String = when (status) {
        401, 403 -> "api_access_denied"
        404 -> "model_unavailable"
        408, 504 -> "request_timeout"
        429 -> "quota_exhausted"
        in 500..599 -> "service_unavailable"
        else -> "request_failed"
    }
}

/** Sends only a user-submitted prompt to Groq; networking runs off the IME/UI thread. */
internal class GroqAiClient(
    private val connectionOpener: (String) -> HttpURLConnection = { url -> URL(url).openConnection() as HttpURLConnection },
) {
    private val executor = Executors.newSingleThreadExecutor(namedThreadFactory())
    private val requests = AtomicInteger(0)
    private val currentConnection = AtomicReference<HttpURLConnection?>(null)
    @Volatile private var closed = false

    fun answer(
        apiKey: String,
        userRequest: String,
        style: AiAnswerStyle,
        targetWordCount: Int?,
        onComplete: (answer: String?, error: String?) -> Unit,
    ) {
        val request = requests.incrementAndGet()
        currentConnection.getAndSet(null)?.disconnect()
        if (apiKey.isBlank()) {
            onComplete(null, "missing_api_key")
            return
        }
        if (userRequest.isBlank()) {
            onComplete(null, "empty_prompt")
            return
        }
        if (userRequest.length > GroqAiProtocol.MAX_PROMPT_CHARS) {
            onComplete(null, "prompt_too_long")
            return
        }
        if (targetWordCount != null && targetWordCount !in setOf(30, 50, 75, 100, 150)) {
            onComplete(null, "invalid_word_limit")
            return
        }
        if (closed) {
            onComplete(null, "request_failed")
            return
        }
        try {
            executor.execute {
                var connection: HttpURLConnection? = null
                try {
                    if (closed || request != requests.get()) throw CancellationException()
                    connection = connectionOpener(GroqAiProtocol.ENDPOINT).apply {
                        connectTimeout = CONNECT_TIMEOUT_MILLIS
                        readTimeout = READ_TIMEOUT_MILLIS
                        requestMethod = "POST"
                        doOutput = true
                        instanceFollowRedirects = false
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("Authorization", "Bearer $apiKey")
                        setRequestProperty("User-Agent", "YamanKeyboard")
                    }
                    currentConnection.set(connection)
                    if (closed || request != requests.get()) throw CancellationException()
                    val payload = GroqAiProtocol.requestBody(userRequest, style, targetWordCount)
                        .toByteArray(StandardCharsets.UTF_8)
                    connection.outputStream.use { output -> output.write(payload) }
                    if (closed || request != requests.get()) throw CancellationException()
                    val code = connection.responseCode
                    if (closed || request != requests.get()) throw CancellationException()
                    val body = readBody(connection, code)
                    if (closed || request != requests.get()) throw CancellationException()
                    if (code !in 200..299) {
                        onComplete(null, GroqAiProtocol.httpError(code))
                    } else {
                        val answer = GroqAiProtocol.responseText(body)
                        onComplete(answer, if (answer == null) "empty_response" else null)
                    }
                } catch (_: CancellationException) {
                    // A newer submission, mode change, timeout or service shutdown superseded this call.
                } catch (_: SocketTimeoutException) {
                    if (!closed && request == requests.get()) onComplete(null, "request_timeout")
                } catch (_: IOException) {
                    if (!closed && request == requests.get()) onComplete(null, "network_unavailable")
                } catch (_: Exception) {
                    if (!closed && request == requests.get()) onComplete(null, "request_failed")
                } finally {
                    connection?.disconnect()
                    if (connection != null) currentConnection.compareAndSet(connection, null)
                }
            }
        } catch (_: RejectedExecutionException) {
            if (!closed && request == requests.get()) onComplete(null, "request_failed")
        }
    }

    fun cancel() {
        requests.incrementAndGet()
        currentConnection.getAndSet(null)?.disconnect()
    }

    fun close() {
        if (closed) return
        closed = true
        cancel()
        executor.shutdownNow()
    }

    private fun readBody(connection: HttpURLConnection, status: Int): String {
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        if (stream == null) return ""
        stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_RESPONSE_BYTES) throw IOException("Response too large")
                output.write(buffer, 0, count)
            }
            return output.toString(StandardCharsets.UTF_8.name())
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 8_000
        private const val READ_TIMEOUT_MILLIS = 30_000
        private const val MAX_RESPONSE_BYTES = 1_000_000

        private fun namedThreadFactory(): ThreadFactory = ThreadFactory { runnable ->
            Thread(runnable, "yaman-groq-ai").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            }
        }
    }
}
