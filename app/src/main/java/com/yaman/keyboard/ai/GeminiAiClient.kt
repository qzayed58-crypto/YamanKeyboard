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

internal enum class AiAnswerStyle {
    AUTO, QUICK, DETAILED;

    companion object {
        fun fromStored(value: String?): AiAnswerStyle = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: AUTO
    }
}

/** Wire-format helpers kept free of network access so request policy can be unit-tested. */
internal object GeminiAiProtocol {
    const val MODEL = "gemini-3.5-flash-lite"
    const val MAX_PROMPT_CHARS = 8_000
    private val WORD_LIMITS = setOf(30, 50, 75, 100, 150)

    /** Private system instruction; never shown in the keyboard UI or sent as a separate user prompt. */
    fun instruction(style: AiAnswerStyle, targetWordCount: Int? = null): String {
        require(targetWordCount == null || targetWordCount in WORD_LIMITS)
        val styleInstruction = when (style) {
            AiAnswerStyle.AUTO -> "Answer the user's request naturally. Infer the appropriate level of detail from the request and context. Be accurate, clear, and helpful. Reply in the same language as the request unless the user asks for another language."
            AiAnswerStyle.QUICK -> "Answer the user's request directly and concisely. Lead with the answer, include only essential context, and avoid unnecessary elaboration. Reply in the same language as the request unless the user asks for another language."
            AiAnswerStyle.DETAILED -> "Give a detailed, well-organized answer to the user's request. Explain important context, relevant steps, and useful nuances, using as much space as needed to answer fully without padding or unrelated material. Do not imply that you searched the web or verified live sources; no search capability is provided in this request. If the user asks about current facts, be transparent about uncertainty. Reply in the same language as the request unless the user asks for another language."
        }
        return if (targetWordCount == null) styleInstruction
        else "$styleInstruction Aim for about $targetWordCount words; treat this as an approximate target rather than a strict limit."
    }

    fun requestBody(userRequest: String, style: AiAnswerStyle, targetWordCount: Int? = null): String {
        require(userRequest.isNotBlank())
        require(userRequest.length <= MAX_PROMPT_CHARS)
        require(targetWordCount == null || targetWordCount in WORD_LIMITS)
        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", instruction(style, targetWordCount))),
        )
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userRequest.trim()))),
        )
        val styleMultiplier = when (style) {
            AiAnswerStyle.QUICK -> 1.0
            AiAnswerStyle.AUTO -> 1.5
            AiAnswerStyle.DETAILED -> 2.5
        }
        val maxOutputTokens = targetWordCount?.let {
            (it * 2.3 * styleMultiplier).toInt().coerceIn(128, 1_800)
        } ?: 1_800
        val generationConfig = JSONObject()
            .put("candidateCount", 1)
            .put("temperature", 0.35)
            .put("maxOutputTokens", maxOutputTokens)
            .put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
        return JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", contents)
            .put("generationConfig", generationConfig)
            .toString()
    }

    fun responseText(responseJson: String): String? = runCatching {
        val candidates = JSONObject(responseJson).optJSONArray("candidates") ?: return null
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
        val text = buildList {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                part.optString("text").takeIf(String::isNotBlank)?.let(::add)
            }
        }.joinToString("\n").trim()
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

    fun ioError(error: IOException): String =
        if (error is SocketTimeoutException) "request_timeout" else "network_unavailable"
}

/** Sends only an explicitly submitted prompt; all networking runs off the IME/UI thread. */
internal class GeminiAiClient(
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
        if (userRequest.length > GeminiAiProtocol.MAX_PROMPT_CHARS) {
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
                    connection = connectionOpener(
                        "https://generativelanguage.googleapis.com/v1beta/models/${GeminiAiProtocol.MODEL}:generateContent",
                    ).apply {
                        connectTimeout = CONNECT_TIMEOUT_MILLIS
                        readTimeout = READ_TIMEOUT_MILLIS
                        requestMethod = "POST"
                        doOutput = true
                        instanceFollowRedirects = false
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("x-goog-api-key", apiKey)
                        setRequestProperty("User-Agent", "YamanKeyboard")
                    }
                    currentConnection.set(connection)
                    if (closed || request != requests.get()) throw CancellationException()
                    val payload = GeminiAiProtocol.requestBody(userRequest, style, targetWordCount).toByteArray(StandardCharsets.UTF_8)
                    connection.outputStream.use { output -> output.write(payload) }
                    if (closed || request != requests.get()) throw CancellationException()
                    val code = connection.responseCode
                    if (closed || request != requests.get()) throw CancellationException()
                    val body = readBody(connection, code)
                    if (closed || request != requests.get()) throw CancellationException()
                    if (code !in 200..299) {
                        onComplete(null, GeminiAiProtocol.httpError(code))
                    } else {
                        val answer = GeminiAiProtocol.responseText(body)
                        onComplete(answer, if (answer == null) "empty_response" else null)
                    }
                } catch (_: CancellationException) {
                    // A newer submission, mode change, timeout or service shutdown superseded this call.
                } catch (error: IOException) {
                    if (!closed && request == requests.get()) onComplete(null, GeminiAiProtocol.ioError(error))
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
            Thread(runnable, "yaman-gemini-ai").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            }
        }
    }
}
