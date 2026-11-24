package com.yaman.keyboard.translate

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
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Wire-format helpers for direct Groq translations through its OpenAI-compatible API. */
internal object GroqTranslationProtocol {
    const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    const val MODELS_ENDPOINT = "https://api.groq.com/openai/v1/models"
    const val MODEL = "openai/gpt-oss-20b"
    const val REQUEST_TIMEOUT_MILLIS = 20_000L
    private const val MAX_OUTPUT_TOKENS = 512

    fun systemPrompt(targetLanguage: String): String =
        "Translate into $targetLanguage. Return only the translated text; no explanation, introduction, notes, quotation marks, or other text. Preserve the meaning and formatting of the source."

    fun requestBody(text: String, targetLanguage: String): String {
        require(text.isNotBlank())
        require(targetLanguage.isNotBlank())
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt(targetLanguage)))
            .put(JSONObject().put("role", "user").put("content", text.trim()))
        return JSONObject()
            .put("model", MODEL)
            .put("messages", messages)
            .put("temperature", 0)
            .put("max_completion_tokens", MAX_OUTPUT_TOKENS)
            .put("stream", false)
            .toString()
    }

    fun supportsTranslation(modelJson: String): Boolean = runCatching {
        val models = JSONObject(modelJson).optJSONArray("data") ?: return false
        (0 until models.length()).any { models.optJSONObject(it)?.optString("id") == MODEL }
    }.getOrDefault(false)

    fun httpError(status: Int): String = when (status) {
        401, 403 -> "api_access_denied"
        404 -> "model_unavailable"
        408, 504 -> "request_timeout"
        429 -> "quota_exhausted"
        in 500..599 -> "service_unavailable"
        else -> "translation_failed"
    }

    fun responseText(responseJson: String): String? = runCatching {
        val choices = JSONObject(responseJson).optJSONArray("choices") ?: return null
        val text = choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")?.trim().orEmpty()
        normalizeTranslationOnlyText(text)
    }.getOrNull()

    fun normalizeTranslationOnlyText(text: String): String? = text
        .trim()
        .replace(Regex("\\s*\\n+\\s*"), " ")
        .replace(Regex("[\\t ]+"), " ")
        .takeIf(String::isNotBlank)
}

/** Direct Groq translation client. It never retries through Gemini or another provider. */
internal class GroqTranslationClient(
    private val connectionOpener: (String) -> HttpURLConnection = { url -> URL(url).openConnection() as HttpURLConnection },
    private val requestTimeoutMillis: Long = GroqTranslationProtocol.REQUEST_TIMEOUT_MILLIS,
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

    /** Checks the key and selected model without sending any translation text. */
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
                    connection = openConnection(GroqTranslationProtocol.MODELS_ENDPOINT, key).apply { requestMethod = "GET" }
                    currentValidationConnection.set(connection)
                    if (closed) throw CancellationException()
                    val code = connection.responseCode
                    val body = readBody(connection, code)
                    if (closed) throw CancellationException()
                    val supported = code in 200..299 && GroqTranslationProtocol.supportsTranslation(body)
                    onComplete(
                        supported,
                        when {
                            supported -> null
                            code in 401..403 -> GroqTranslationProtocol.httpError(code)
                            code == 404 -> "model_unavailable"
                            code == 429 -> "quota_exhausted"
                            code in 500..599 -> "service_unavailable"
                            else -> "validation_failed"
                        },
                    )
                } catch (_: CancellationException) {
                    // Service shutdown or an explicit cancellation.
                } catch (_: SocketTimeoutException) {
                    if (!closed) onComplete(false, "request_timeout")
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
        currentTranslationConnection.getAndSet(null)?.disconnect()
        if (key.isBlank()) {
            onComplete(null, "invalid_key")
            return
        }
        if (text.isBlank() || targetLanguage.isBlank()) {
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
                    connection = openConnection(GroqTranslationProtocol.ENDPOINT, key).apply {
                        requestMethod = "POST"
                        doOutput = true
                        instanceFollowRedirects = false
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    requestConnection.set(connection)
                    currentTranslationConnection.set(connection)
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val payload = GroqTranslationProtocol.requestBody(text, targetLanguage).toByteArray(StandardCharsets.UTF_8)
                    connection.outputStream.use { output -> output.write(payload) }
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val code = connection.responseCode
                    if (!isCurrent(request, completed)) throw CancellationException()
                    val body = readBody(connection, code)
                    if (!isCurrent(request, completed)) throw CancellationException()
                    if (code !in 200..299) {
                        finish(null, GroqTranslationProtocol.httpError(code))
                    } else {
                        val translated = GroqTranslationProtocol.responseText(body)
                        if (translated == null) finish(null, "translation_failed") else finish(translated, null)
                    }
                } catch (_: CancellationException) {
                    // A later submission, timeout, or service shutdown superseded this call.
                } catch (_: SocketTimeoutException) {
                    finish(null, "request_timeout")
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
        setRequestProperty("Authorization", "Bearer $key")
        setRequestProperty("User-Agent", "YamanKeyboard")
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
        private const val MAX_RESPONSE_BYTES = 1_000_000

        private fun namedThreadFactory(role: String): ThreadFactory = ThreadFactory { runnable ->
            Thread(runnable, "yaman-groq-translation-$role").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
            }
        }
    }
}
