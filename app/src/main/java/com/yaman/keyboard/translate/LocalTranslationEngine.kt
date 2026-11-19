package com.yaman.keyboard.translate

import android.content.Context
import android.text.Html
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Online translation backed by MyMemory. Source-language detection happens locally;
 * only text entered in the translation panel is sent to the service.
 * No translation model is downloaded or stored on the device.
 */
class LocalTranslationEngine(@Suppress("UNUSED_PARAMETER") context: Context) {
    private val identifier = LanguageIdentification.getClient()
    private val executor = Executors.newSingleThreadExecutor()
    private val requests = AtomicInteger(0)
    @Volatile private var currentConnection: HttpURLConnection? = null
    @Volatile private var closed = false

    fun translate(
        text: String,
        targetTag: String,
        onStatus: (String) -> Unit,
        onComplete: (translated: String?, error: String?) -> Unit,
    ) {
        val request = requests.incrementAndGet()
        val target = TranslateLanguage.fromLanguageTag(targetTag)
        if (target == null) {
            onComplete(null, "unsupported_target")
            return
        }
        if (text.isBlank()) {
            onComplete(null, "empty_text")
            return
        }

        onStatus("detecting")
        identifier.identifyLanguage(text)
            .addOnSuccessListener { detectedTag ->
                if (request != requests.get() || closed) return@addOnSuccessListener
                val sourceTag = serviceLanguageTag(detectedTag)
                val source = sourceTag?.let { TranslateLanguage.fromLanguageTag(it) }
                if (sourceTag == null || source == null) {
                    onComplete(null, "unknown_source")
                    return@addOnSuccessListener
                }
                if (source == target) {
                    onComplete(text, null)
                    return@addOnSuccessListener
                }

                onStatus("translating")
                executor.execute {
                    try {
                        val chunks = TranslationTextChunker.split(text)
                        val translated = chunks.map { chunk ->
                            if (request != requests.get() || closed) throw CancellationException()
                            if (chunk.text.isBlank()) "" else translateChunk(chunk.text, sourceTag, targetTag, request)
                        }.mapIndexed { index, part -> part + chunks[index].separatorAfter }
                            .joinToString("")
                        if (request == requests.get() && !closed) onComplete(translated, null)
                    } catch (_: CancellationException) {
                        // A newer edit or panel close superseded this request.
                    } catch (e: Exception) {
                        if (request == requests.get() && !closed) {
                            val error = if (e is IOException && e !is TranslationServiceException) {
                                "network_unavailable"
                            } else {
                                "translation_failed"
                            }
                            onComplete(null, error)
                        }
                    } finally {
                        currentConnection = null
                    }
                }
            }
            .addOnFailureListener {
                if (request == requests.get() && !closed) onComplete(null, "language_detection_failed")
            }
    }

    private fun translateChunk(text: String, sourceTag: String, targetTag: String, request: Int): String {
        val query = URLEncoder.encode(text, StandardCharsets.UTF_8.name())
        val pair = URLEncoder.encode("$sourceTag|$targetTag", StandardCharsets.UTF_8.name())
        val connection = (URL("https://api.mymemory.translated.net/get?q=$query&langpair=$pair").openConnection() as HttpURLConnection)
            .apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "YamanKeyboard/0.1.15")
            }
        currentConnection = connection
        try {
            if (request != requests.get() || closed) throw CancellationException()
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (request != requests.get() || closed) throw CancellationException()
            val root = JSONObject(body)
            if (status !in 200..299 || root.optInt("responseStatus") != 200) {
                throw TranslationServiceException()
            }
            val value = root.optJSONObject("responseData")?.optString("translatedText").orEmpty()
            if (value.isBlank()) throw TranslationServiceException()
            return Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim()
        } finally {
            connection.disconnect()
            if (currentConnection === connection) currentConnection = null
        }
    }

    private fun serviceLanguageTag(tag: String?): String? {
        if (tag.isNullOrBlank() || tag == "und") return null
        return when (tag.lowercase()) {
            "zh", "zh-hans", "zh-cn" -> "zh-CN"
            "zh-hant", "zh-tw" -> "zh-TW"
            else -> tag
        }
    }

    private class TranslationServiceException : Exception()

    fun cancel() {
        requests.incrementAndGet()
        currentConnection?.disconnect()
        currentConnection = null
    }

    fun close() {
        if (closed) return
        closed = true
        cancel()
        executor.shutdownNow()
        identifier.close()
    }

    companion object {
        fun isSupported(targetTag: String): Boolean = TranslateLanguage.fromLanguageTag(targetTag) != null
    }
}
