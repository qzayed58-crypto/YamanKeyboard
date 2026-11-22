package com.yaman.keyboard.translate

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Wire-format helpers kept free of networking so the safety constraints can be unit-tested. */
internal object GeminiTranslationProtocol {
    const val MODEL = "gemini-3.5-flash-lite"
    const val THINKING_LEVEL = "minimal"
    const val REQUEST_TIMEOUT_MILLIS = 20_000L

    fun prompt(text: String, targetLanguage: String): String =
        "Translate the text below into $targetLanguage. Return only the translated text; no explanation, introduction, notes, quotation marks, or other text:\n\n$text"

    fun requestBody(text: String, targetLanguage: String): String {
        val contents = org.json.JSONArray().put(
            JSONObject().put(
                "parts",
                org.json.JSONArray().put(JSONObject().put("text", prompt(text, targetLanguage))),
            ),
        )
        val generationConfig = JSONObject()
            .put("candidateCount", 1)
            .put("temperature", 0)
            .put("maxOutputTokens", 512)
            .put("thinkingConfig", JSONObject().put("thinkingLevel", THINKING_LEVEL))
        return JSONObject()
            .put("contents", contents)
            .put("generationConfig", generationConfig)
            .toString()
    }

    fun supportsTranslation(modelJson: String): Boolean = runCatching {
        val model = JSONObject(modelJson)
        val methods = model.optJSONArray("supportedGenerationMethods") ?: return false
        (0 until methods.length()).any { methods.optString(it) == "generateContent" }
    }.getOrDefault(false)

    fun httpError(status: Int, body: String): String {
        val lower = body.lowercase()
        if (status == 429 || status == 403 && listOf("resource_exhausted", "quota", "rate limit", "rate_limit").any(lower::contains)) {
            return "quota_exhausted"
        }
        return when (status) {
            401, 403 -> "api_access_denied"
            404 -> "model_unavailable"
            408, 504 -> "request_timeout"
            400 -> "request_rejected"
            else -> "translation_failed"
        }
    }

    fun responseText(responseJson: String): String? = runCatching {
        val root = JSONObject(responseJson)
        val candidates = root.optJSONArray("candidates") ?: return null
        val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        val text = buildList {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                part.optString("text").takeIf(String::isNotBlank)?.let(::add)
            }
        }.joinToString(" ").trim()
        normalizeTranslationOnlyText(text)
    }.getOrNull()

    fun normalizeTranslationOnlyText(text: String): String? = text
        .trim()
        .replace(Regex("\\s*\\n+\\s*"), " ")
        .replace(Regex("[\\t ]+"), " ")
        .takeIf(String::isNotBlank)
}

/**
 * Direct, single-model Gemini client. Validation and translation have separate workers so a
 * model-access check cannot sit ahead of a translation. Network and JSON work never run on the UI thread.
 */
internal class GeminiTranslationClient(
    private val connectionOpener: (String) -> HttpURLConnection = { url -> URL(url).openConnection() as HttpURLConnection },
    private val requestTimeoutMillis: Long = GeminiTranslationProtocol.REQUEST_TIMEOUT_MILLIS,
) {
    private val validationExecutor = Executors.newSingleThreadExecutor(namedThreadFactory("validation"))
    private val translationExecutor = Executors.newSingleThreadExecutor(namedThreadFactory("translation"))
    private val timeoutScheduler = Executors.newSingleThreadScheduledExecutor(namedThreadFactory("deadline"))
    private val requests = AtomicInteger(0)
    private val currentTranslationConnection = AtomicReference<HttpURLConnection?>(null)
    private val currentValidationConnection = AtomicReference<HttpURLConnection?>(null)
    @Volatile private var closed = false

    init {
        require(requestTimeoutMillis > 0)
    }

    /** Checks model access using no translation text. This does not establish billing/free-tier eligibility. */
    fun validateKey(key: String, onComplete: (valid: Boolean, error: String?) -> Unit) {
        if (key.isBlank() || closed) {
            onComplete(false, "invalid_key")
            return
        }
        try {
            validationExecutor.execute {
                var connection: HttpURLConnection? = null
                try {
                    if (closed) throw CancellationException()
                    connection = openConnection("https://generativelanguage.googleapis.com/v1beta/models/${GeminiTranslationProtocol.MODEL}", key)
                    currentValidationConnection.set(connection)
                    if (closed) throw CancellationException()
                    connection.requestMethod = "GET"
                    val code = connection.responseCode
                    val body = readBody(connection, code)
                    if (closed) throw CancellationException()
                    val supported = code in 200..299 && GeminiTranslationProtocol.supportsTranslation(body)
                    onComplete(
                        supported,
                        when {
                            supported -> null
                            code in 401..403 -> if (GeminiTranslationProtocol.httpError(code, body) == "quota_exhausted") "quota_exhausted" else "invalid_key"
                            code == 404 -> "model_unavailable"
                            code == 429 -> "quota_exhausted"
                            else -> "validation_failed"
                        },
                    )
                } catch (_: CancellationException) {
                    // The IME service is closing.
                } catch (_: IOException) {
                    if (!closed) onComplete(false, "network_unavailable")
                } catch (_: Exception) {
                    if (!closed) onComplete(false, "validation_failed")
                } finally {
                    connection?.disconnect()
                    if (connection != null) currentValidationConnection.compareAndSet(connection, null)
                }
            }
        } catch (_: RejectedExecutionException) {
            onComplete(false, "validation_failed")
        }
    }

    fun translate(
        key: String,
        text: String,
        targetLanguage: String,
        onStatus: (String) -> Unit,
        onComplete: (translated: String?, error: String?) -> Unit,
    ) {
        val request = requests.incrementAndGet()
        if (key.isBlank()) {
            onComplete(null, "invalid_key")
            return
        }
        if (text.isBlank()) {
            onComplete(null, "empty_text")
            return
        }
        if (closed) {
            onComplete(null, "translation_failed")
            return
        }

        onStatus("translating")
        val completed = AtomicBoolean(false)
        val requestConnection = AtomicReference<HttpURLConnection?>(null)
        val deadline = AtomicReference<ScheduledFuture<*>?>(null)
        val finish: (String?, String?) -> Unit = { translated, error ->
            if (request == requests.get() && !closed && completed.compareAndSet(false, true)) {
                deadline.get()?.cancel(false)
                onComplete(translated, error)
            }
        }

        try {
            deadline.set(timeoutScheduler.schedule({
                if (request == requests.get() && !closed && completed.compareAndSet(false, true) &&
                    requests.compareAndSet(request, request + 1) && !closed
                ) {
                    requestConnection.get()?.let { connection ->
                        connection.disconnect()
                        currentTranslationConnection.compareAndSet(connection, null)
                    }
                    onComplete(null, "request_timeout")
                }
            }, requestTimeoutMillis, TimeUnit.MILLISECONDS))
        } catch (_: RejectedExecutionException) {
            finish(null, "translation_failed")
            return
        }

        try {
            translationExecutor.execute {
                var connection: HttpURLConnection? = null
                try {
                    if (!isCurrent(request, completed)) throw CancellationException()
                    connection = openConnection(
                        "https://generativelanguage.googleapis.com/v1beta/models/${GeminiTranslationProtocol.MODEL}:generateContent",
                        key,
                    ).apply {
                        requestMethod = "POST"
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    requestConnection.set(connection)
                    currentTranslationConnection.set(connection)
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val payload = GeminiTranslationProtocol.requestBody(text, targetLanguage)
                    connection.outputStream.use { output -> output.write(payload.toByteArray(StandardCharsets.UTF_8)) }
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val code = connection.responseCode
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val body = readBody(connection, code)
                    if (!isCurrent(request, completed)) throw CancellationException()
                    if (code !in 200..299) {
                        finish(null, GeminiTranslationProtocol.httpError(code, body))
                    } else {
                        val translated = GeminiTranslationProtocol.responseText(body)
                        if (translated == null) finish(null, "translation_failed")
                        else finish(translated, null)
                    }
                } catch (_: CancellationException) {
                    // A later explicit submission, timeout, or service shutdown superseded this request.
                } catch (_: IOException) {
                    finish(null, "network_unavailable")
                } catch (_: Exception) {
                    finish(null, "translation_failed")
                } finally {
                    deadline.get()?.cancel(false)
                    connection?.disconnect()
                    if (connection != null) {
                        requestConnection.compareAndSet(connection, null)
                        currentTranslationConnection.compareAndSet(connection, null)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            deadline.get()?.cancel(false)
            finish(null, "translation_failed")
        }
    }

    private fun isCurrent(request: Int, completed: AtomicBoolean): Boolean =
        !closed && request == requests.get() && !completed.get()

    private fun openConnection(url: String, key: String): HttpURLConnection = connectionOpener(url).apply {
        connectTimeout = CONNECT_TIMEOUT_MILLIS
        readTimeout = READ_TIMEOUT_MILLIS
        setRequestProperty("Accept", "application/json")
        setRequestProperty("x-goog-api-key", key)
        setRequestProperty("User-Agent", "YamanKeyboard")
    }

    private fun readBody(connection: HttpURLConnection, status: Int): String {
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        return stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    fun cancel() {
        requests.incrementAndGet()
        currentTranslationConnection.getAndSet(null)?.disconnect()
    }

    fun close() {
        if (closed) return
        closed = true
        cancel()
        currentValidationConnection.getAndSet(null)?.disconnect()
        validationExecutor.shutdownNow()
        translationExecutor.shutdownNow()
        timeoutScheduler.shutdownNow()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 8_000
        private const val READ_TIMEOUT_MILLIS = 12_000

        private fun namedThreadFactory(role: String): ThreadFactory = ThreadFactory { runnable ->
            Thread(runnable, "yaman-gemini-$role").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            }
        }
    }
}
