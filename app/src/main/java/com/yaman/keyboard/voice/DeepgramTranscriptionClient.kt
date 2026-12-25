package com.yaman.keyboard.voice

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

internal class DeepgramTranscriptionException(val code: String) : IOException(code)

/** Sends one complete audio file to Deepgram's pre-recorded speech-to-text endpoint. */
internal class DeepgramTranscriptionClient(
    private val endpoint: URL = URL(ENDPOINT),
) {
    fun transcribe(
        audioFile: File,
        apiKey: String,
        cancellation: GroqTranscriptionCancellation = GroqTranscriptionCancellation(),
    ): String {
        cancellation.throwIfCancelled()
        if (apiKey.isBlank()) throw DeepgramTranscriptionException("missing_api_key")
        if (!audioFile.isFile || audioFile.length() <= 0L) throw DeepgramTranscriptionException("empty_audio")
        if (audioFile.length() > MAX_AUDIO_BYTES) throw DeepgramTranscriptionException("file_too_large")

        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Token ${apiKey.trim()}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "audio/mp4")
            setFixedLengthStreamingMode(audioFile.length())
        }
        cancellation.attach(connection)

        try {
            cancellation.throwIfCancelled()
            connection.outputStream.use { output ->
                FileInputStream(audioFile).use { input -> input.copyTo(output, BUFFER_SIZE) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = runCatching {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw DeepgramTranscriptionException(
                    DeepgramTranscriptionProtocol.httpError(status, errorBody),
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = DeepgramTranscriptionProtocol.transcript(body)
            if (text.isNullOrBlank()) throw DeepgramTranscriptionException("empty_transcript")
            cancellation.throwIfCancelled()
            return text
        } catch (error: DeepgramTranscriptionException) {
            throw error
        } catch (error: GroqTranscriptionException) {
            throw DeepgramTranscriptionException(error.code)
        } catch (_: SocketTimeoutException) {
            throw DeepgramTranscriptionException(if (cancellation.isCancelled()) "cancelled" else "request_timeout")
        } catch (_: IOException) {
            throw DeepgramTranscriptionException(
                if (cancellation.isCancelled() || Thread.currentThread().isInterrupted) "cancelled" else "network_error",
            )
        } finally {
            cancellation.detach(connection)
            connection.disconnect()
        }
    }

    companion object {
        const val ENDPOINT = DeepgramTranscriptionProtocol.ENDPOINT
        const val MODEL = DeepgramTranscriptionProtocol.MODEL
        const val MAX_AUDIO_BYTES = DeepgramTranscriptionProtocol.MAX_AUDIO_BYTES
        const val REQUEST_TIMEOUT_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 120_000
        private const val BUFFER_SIZE = 32 * 1024
    }
}

/** Request/response helpers for Deepgram Nova pre-recorded transcription. */
internal object DeepgramTranscriptionProtocol {
    const val MODEL = "nova-3"
    const val ENDPOINT = "https://api.deepgram.com/v1/listen?model=$MODEL&smart_format=true&detect_language=true"
    const val MAX_AUDIO_BYTES = 25_000_000L
    private const val HTTP_PAYMENT_REQUIRED = 402
    private const val HTTP_TOO_MANY_REQUESTS = 429

    fun transcript(response: String): String? = runCatching {
        val channels = JSONObject(response).optJSONObject("results")?.optJSONArray("channels") ?: return@runCatching null
        if (channels.length() == 0) return@runCatching null
        val alternatives = channels.optJSONObject(0)?.optJSONArray("alternatives") ?: return@runCatching null
        if (alternatives.length() == 0) return@runCatching null
        alternatives.optJSONObject(0)?.optString("transcript")?.trim()?.takeIf(String::isNotBlank)
    }.getOrNull()

    fun httpError(status: Int, errorBody: String = ""): String = when {
        status == HTTP_TOO_MANY_REQUESTS || status == HTTP_PAYMENT_REQUIRED -> "quota_exhausted"
        status == HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> "file_too_large"
        status == HttpURLConnection.HTTP_UNAUTHORIZED -> "invalid_api_key"
        status == HttpURLConnection.HTTP_FORBIDDEN &&
            (errorBody.contains("quota", ignoreCase = true) || errorBody.contains("insufficient", ignoreCase = true)) -> "quota_exhausted"
        status == HttpURLConnection.HTTP_FORBIDDEN -> "invalid_api_key"
        status == HttpURLConnection.HTTP_BAD_REQUEST || status == HttpURLConnection.HTTP_UNSUPPORTED_TYPE -> "request_rejected"
        else -> "service_unavailable"
    }
}
