package com.yaman.keyboard.translate

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Wire-format helpers kept free of networking so the safety constraints can be unit-tested. */
internal object GeminiTranslationProtocol {
    const val MODEL = "gemini-3.8-flash"

    fun prompt(text: String, targetLanguage: String): String =
        "Translate the following text into $targetLanguage. Return only the translation, with no explanation, introduction, or quotation marks:\n\n$text"

    fun requestBody(text: String, targetLanguage: String): String {
        val escapedPrompt = jsonString(prompt(text, targetLanguage))
        return """{"contents":[{"parts":[{"text":"$escapedPrompt"}]}],"generationConfig":{"candidateCount":1,"temperature":0,"maxOutputTokens":512}}"""
    }

    private fun jsonString(value: String): String = buildString(value.length + 16) {
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u%04x".format(char.code)) else append(char)
            }
        }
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

/** Direct, single-model Gemini client. It never retries with a paid model or logs request/key data. */
class GeminiTranslationClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val requests = AtomicInteger(0)
    @Volatile private var currentTranslationConnection: HttpURLConnection? = null
    @Volatile private var closed = false

    /** Checks model access using no translation text. This does not establish billing/free-tier eligibility. */
    fun validateKey(key: String, onComplete: (valid: Boolean, error: String?) -> Unit) {
        if (key.isBlank() || closed) {
            onComplete(false, "invalid_key")
            return
        }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = openConnection("https://generativelanguage.googleapis.com/v1beta/models/${GeminiTranslationProtocol.MODEL}", key)
                connection.requestMethod = "GET"
                val code = connection.responseCode
                val body = readBody(connection, code)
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
            } catch (_: IOException) {
                onComplete(false, "network_unavailable")
            } catch (_: Exception) {
                onComplete(false, "validation_failed")
            } finally {
                connection?.disconnect()
            }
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
        onStatus("translating")
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                if (request != requests.get() || closed) throw CancellationException()
                connection = openConnection(
                    "https://generativelanguage.googleapis.com/v1beta/models/${GeminiTranslationProtocol.MODEL}:generateContent",
                    key,
                ).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                currentTranslationConnection = connection
                val payload = GeminiTranslationProtocol.requestBody(text, targetLanguage)
                connection.outputStream.use { output -> output.write(payload.toByteArray(StandardCharsets.UTF_8)) }
                if (request != requests.get() || closed) throw CancellationException()
                val code = connection.responseCode
                val body = readBody(connection, code)
                if (request != requests.get() || closed) throw CancellationException()
                if (code !in 200..299) {
                    onComplete(null, GeminiTranslationProtocol.httpError(code, body))
                } else {
                    val translated = GeminiTranslationProtocol.responseText(body)
                    if (translated == null) onComplete(null, "translation_failed")
                    else onComplete(translated, null)
                }
            } catch (_: CancellationException) {
                // A later explicit submission superseded this request.
            } catch (_: IOException) {
                if (request == requests.get() && !closed) onComplete(null, "network_unavailable")
            } catch (_: Exception) {
                if (request == requests.get() && !closed) onComplete(null, "translation_failed")
            } finally {
                connection?.disconnect()
                if (currentTranslationConnection === connection) currentTranslationConnection = null
            }
        }
    }

    private fun openConnection(url: String, key: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 25_000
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
        currentTranslationConnection?.disconnect()
        currentTranslationConnection = null
    }

    fun close() {
        if (closed) return
        closed = true
        cancel()
        executor.shutdownNow()
    }
}
