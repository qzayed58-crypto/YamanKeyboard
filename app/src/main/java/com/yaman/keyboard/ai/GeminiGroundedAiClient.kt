package com.yaman.keyboard.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal data class GeminiGroundedAnswer(
    val text: String,
    val searchEntryPointHtml: String,
    val searchQueryCount: Int,
)

/** Free-tier-only wire protocol. Gemini 2.5 grounding is quota/billed per prompt, not per query. */
internal object GeminiGroundedAiProtocol {
    const val MODEL = "gemini-2.5-flash-lite"
    const val MAX_PROMPT_CHARS = GeminiAiProtocol.MAX_PROMPT_CHARS
    private val WORD_LIMITS = setOf(30, 50, 75, 100, 150)

    fun requestBody(userRequest: String, style: AiAnswerStyle, targetWordCount: Int? = null): String {
        require(userRequest.isNotBlank())
        require(userRequest.length <= MAX_PROMPT_CHARS)
        require(targetWordCount == null || targetWordCount in WORD_LIMITS)
        val styleDescription = when (style) {
            AiAnswerStyle.QUICK -> "Answer concisely and directly."
            AiAnswerStyle.AUTO -> "Choose a useful level of detail based on the question."
            AiAnswerStyle.DETAILED -> "Give a detailed, organized answer without unrelated filler."
        }
        val instruction = buildString {
            append("Use Google Search grounding when it can improve accuracy or provide current information. ")
            append("Base factual claims on the returned search sources, cite source numbers in the answer, and be transparent when sources are limited or disagree. ")
            append(styleDescription)
            append(" Reply in the same language as the user's request unless asked otherwise.")
            if (targetWordCount != null) append(" Aim for about $targetWordCount words.")
        }
        val maxOutputTokens = targetWordCount?.let { (it * 2.3).toInt().coerceIn(128, 1_800) } ?: 1_800
        return JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction))))
            .put("contents", JSONArray().put(
                JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userRequest.trim()))),
            ))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            .put("generationConfig", JSONObject()
                .put("candidateCount", 1)
                .put("temperature", 0.35)
                .put("maxOutputTokens", maxOutputTokens))
            .toString()
    }

    fun response(responseJson: String): GeminiGroundedAnswer? = runCatching {
        val candidate = JSONObject(responseJson).optJSONArray("candidates")?.optJSONObject(0) ?: return null
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: return null
        var text = buildList {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                part.optString("text").takeIf(String::isNotBlank)?.let(::add)
            }
        }.joinToString("\n").trim()
        if (text.isBlank()) return null

        val metadata = candidate.optJSONObject("groundingMetadata")
        val chunks = metadata?.optJSONArray("groundingChunks") ?: JSONArray()
        val sources = buildList {
            for (index in 0 until chunks.length()) {
                val web = chunks.optJSONObject(index)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri").takeIf { it.startsWith("https://") } ?: continue
                val title = web.optString("title").ifBlank { uri }
                add(index to (title to uri))
            }
        }
        val sourceIds = sources.map { it.first }.toSet()
        val supports = metadata?.optJSONArray("groundingSupports") ?: JSONArray()
        val insertions = mutableListOf<Pair<Int, String>>()
        for (index in 0 until supports.length()) {
            val support = supports.optJSONObject(index) ?: continue
            val end = support.optJSONObject("segment")?.optInt("endIndex", -1) ?: -1
            if (end !in 0..text.length) continue
            val referenced = support.optJSONArray("groundingChunkIndices") ?: continue
            val ids = buildList {
                for (sourceIndex in 0 until referenced.length()) {
                    val id = referenced.optInt(sourceIndex, -1)
                    if (id in sourceIds) add(id + 1)
                }
            }.distinct()
            if (ids.isNotEmpty()) insertions += end to ids.joinToString(prefix = " [", postfix = "]", separator = ", ")
        }
        insertions.sortedByDescending { it.first }.forEach { (position, citation) ->
            text = text.substring(0, position) + citation + text.substring(position)
        }
        if (sources.isNotEmpty()) {
            val heading = "\n\n${if (text.any { it.code in 0x0600..0x06FF }) "المصادر" else "Sources"}:\n"
            text += heading + sources.joinToString("\n") { (index, source) -> "[${index + 1}] ${source.first} — ${source.second}" }
        }
        val entryPointHtml = metadata?.optJSONObject("searchEntryPoint")?.optString("renderedContent").orEmpty()
        val queryCount = metadata?.optJSONArray("webSearchQueries")?.length() ?: 0
        GeminiGroundedAnswer(text, entryPointHtml, queryCount)
    }.getOrNull()

    fun httpError(statusCode: Int, responseBody: String): String {
        if (statusCode == 429) return "quota_exhausted"
        if (statusCode == 403 && isQuotaOrRateLimit(responseBody)) return "quota_exhausted"
        return GeminiAiProtocol.httpError(statusCode)
    }

    private fun isQuotaOrRateLimit(responseBody: String): Boolean = runCatching {
        val error = JSONObject(responseBody).optJSONObject("error") ?: return false
        val details = error.optJSONArray("details")?.toString().orEmpty()
        sequenceOf(error.optString("status"), error.optString("message"), details)
            .map(String::lowercase)
            .any { value ->
                value.contains("resource_exhausted") || value.contains("quota") ||
                    value.contains("rate limit") || value.contains("rate_limit")
            }
    }.getOrDefault(false)
}

/** Sends a single explicitly submitted request with Google Search enabled; never changes model on error. */
internal class GeminiGroundedAiClient(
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
        onComplete: (answer: GeminiGroundedAnswer?, error: String?) -> Unit,
    ) {
        val request = requests.incrementAndGet()
        currentConnection.getAndSet(null)?.disconnect()
        if (apiKey.isBlank()) return onComplete(null, "missing_api_key")
        if (userRequest.isBlank()) return onComplete(null, "empty_prompt")
        if (userRequest.length > GeminiGroundedAiProtocol.MAX_PROMPT_CHARS) return onComplete(null, "prompt_too_long")
        if (targetWordCount != null && targetWordCount !in setOf(30, 50, 75, 100, 150)) return onComplete(null, "invalid_word_limit")
        if (closed) return onComplete(null, "request_failed")
        try {
            executor.execute {
                var connection: HttpURLConnection? = null
                try {
                    if (closed || request != requests.get()) throw CancellationException()
                    connection = connectionOpener(
                        "https://generativelanguage.googleapis.com/v1beta/models/${GeminiGroundedAiProtocol.MODEL}:generateContent",
                    ).apply {
                        connectTimeout = 8_000
                        readTimeout = 30_000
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
                    val payload = GeminiGroundedAiProtocol.requestBody(userRequest, style, targetWordCount)
                        .toByteArray(StandardCharsets.UTF_8)
                    connection.outputStream.use { it.write(payload) }
                    if (closed || request != requests.get()) throw CancellationException()
                    val code = connection.responseCode
                    if (closed || request != requests.get()) throw CancellationException()
                    val body = readBody(connection, code)
                    if (closed || request != requests.get()) throw CancellationException()
                    if (code !in 200..299) onComplete(null, GeminiGroundedAiProtocol.httpError(code, body))
                    else {
                        val answer = GeminiGroundedAiProtocol.response(body)
                        onComplete(answer, if (answer == null) "empty_response" else null)
                    }
                } catch (_: CancellationException) {
                    // Superseded by a newer request or service shutdown.
                } catch (_: java.net.SocketTimeoutException) {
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
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream ?: return ""
        stream.use {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_RESPONSE_BYTES) throw IOException("Response too large")
                output.write(buffer, 0, count)
            }
            return output.toString(StandardCharsets.UTF_8.name())
        }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1_000_000
        private fun namedThreadFactory(): ThreadFactory = ThreadFactory { runnable ->
            Thread(runnable, "yaman-gemini-grounded-ai").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            }
        }
    }
}
