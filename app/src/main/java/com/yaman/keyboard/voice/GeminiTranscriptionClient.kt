package com.yaman.keyboard.voice

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

internal class GeminiTranscriptionException(val code: String) : IOException(code)

/** Sends one inline audio input to Google's dedicated transcription model. */
internal class GeminiTranscriptionClient(
    private val endpoint: URL = URL(ENDPOINT),
) {
    fun transcribe(
        audioFile: File,
        apiKey: String,
        cancellation: GroqTranscriptionCancellation = GroqTranscriptionCancellation(),
    ): String {
        cancellation.throwIfCancelled()
        if (apiKey.isBlank()) throw GeminiTranscriptionException("invalid_api_key")
        if (!audioFile.isFile || audioFile.length() <= 0L) throw GeminiTranscriptionException("empty_audio")
        // Check before reading or opening a connection; base64 expansion remains below the API's 20 MB limit.
        if (audioFile.length() > GeminiTranscriptionProtocol.MAX_AUDIO_BYTES) throw GeminiTranscriptionException("file_too_large")

        val audio = try {
            audioFile.readBytes()
        } catch (_: IOException) {
            throw GeminiTranscriptionException("audio_read_failed")
        }
        if (audio.isEmpty()) throw GeminiTranscriptionException("empty_audio")
        if (audio.size.toLong() > GeminiTranscriptionProtocol.MAX_AUDIO_BYTES) throw GeminiTranscriptionException("file_too_large")

        val requestBody = GeminiTranscriptionProtocol.requestBody(audio)

        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        cancellation.attach(connection)

        try {
            cancellation.throwIfCancelled()
            connection.outputStream.use { output -> output.write(requestBody.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = runCatching {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw GeminiTranscriptionException(
                    GeminiTranscriptionProtocol.httpError(status, errorBody),
                )
            }
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val transcript = GeminiTranscriptionProtocol.transcript(response)
            if (transcript.isNullOrBlank()) throw GeminiTranscriptionException("empty_transcript")
            cancellation.throwIfCancelled()
            return transcript
        } catch (error: GeminiTranscriptionException) {
            throw error
        } catch (error: GroqTranscriptionException) {
            throw GeminiTranscriptionException(error.code)
        } catch (_: SocketTimeoutException) {
            throw GeminiTranscriptionException(if (cancellation.isCancelled()) "cancelled" else "request_timeout")
        } catch (_: IOException) {
            throw GeminiTranscriptionException(
                if (cancellation.isCancelled() || Thread.currentThread().isInterrupted) "cancelled" else "network_error",
            )
        } finally {
            cancellation.detach(connection)
            connection.disconnect()
        }
    }

    companion object {
        const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
        const val MODEL = GeminiTranscriptionProtocol.MODEL
        const val MIME_TYPE = GeminiTranscriptionProtocol.MIME_TYPE
        const val MAX_AUDIO_BYTES = GeminiTranscriptionProtocol.MAX_AUDIO_BYTES
        const val REQUEST_TIMEOUT_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 120_000
    }
}

/** Request/response helpers for the transcription-only Gemini Interactions API. */
internal object GeminiTranscriptionProtocol {
    const val MODEL = "gemini-3.5-transcribe"
    const val MIME_TYPE = "audio/m4a"
    const val MAX_AUDIO_BYTES = 12L * 1024L * 1024L

    fun requestBody(audio: ByteArray): String = JSONObject()
        .put("model", MODEL)
        .put(
            "input",
            JSONArray().put(
                JSONObject()
                    .put("type", "audio")
                    .put("data", encodeBase64(audio))
                    .put("mime_type", MIME_TYPE),
            ),
        )
        .put("store", false)
        .toString()

    private fun encodeBase64(input: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val output = StringBuilder(((input.size + 2) / 3) * 4)
        var offset = 0
        while (offset < input.size) {
            val first = input[offset].toInt() and 0xff
            val hasSecond = offset + 1 < input.size
            val hasThird = offset + 2 < input.size
            val second = if (hasSecond) input[offset + 1].toInt() and 0xff else 0
            val third = if (hasThird) input[offset + 2].toInt() and 0xff else 0
            output.append(alphabet[first ushr 2])
            output.append(alphabet[((first and 0x03) shl 4) or (second ushr 4)])
            output.append(if (hasSecond) alphabet[((second and 0x0f) shl 2) or (third ushr 6)] else '=')
            output.append(if (hasThird) alphabet[third and 0x3f] else '=')
            offset += 3
        }
        return output.toString()
    }

    fun transcript(response: String): String? = runCatching {
        JSONObject(response).optString("output_text").trim().takeIf(String::isNotBlank)
    }.getOrNull()

    fun httpError(status: Int, errorBody: String = ""): String = when {
        status == HTTP_TOO_MANY_REQUESTS -> "quota_exhausted"
        status == HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> "file_too_large"
        status == HttpURLConnection.HTTP_UNAUTHORIZED -> "invalid_api_key"
        status == HttpURLConnection.HTTP_FORBIDDEN &&
            (errorBody.contains("RESOURCE_EXHAUSTED", ignoreCase = true) || errorBody.contains("quota", ignoreCase = true)) -> "quota_exhausted"
        status == HttpURLConnection.HTTP_FORBIDDEN -> "invalid_api_key"
        status == HttpURLConnection.HTTP_BAD_REQUEST || status == HttpURLConnection.HTTP_UNSUPPORTED_TYPE -> "request_rejected"
        else -> "service_unavailable"
    }

    private const val HTTP_TOO_MANY_REQUESTS = 429
}
