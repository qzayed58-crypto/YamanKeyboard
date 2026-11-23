package com.yaman.keyboard.voice

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal class GroqTranscriptionException(val code: String) : IOException(code)

/** Sends one complete audio file to Groq's audio-transcription endpoint only. */
internal class GroqTranscriptionClient(
    private val endpoint: URL = URL(ENDPOINT),
) {
    fun transcribe(audioFile: File, apiKey: String): String {
        if (apiKey.isBlank()) throw GroqTranscriptionException("missing_api_key")
        if (!audioFile.isFile || audioFile.length() <= 0L) throw GroqTranscriptionException("empty_audio")
        if (audioFile.length() > MAX_AUDIO_BYTES) throw GroqTranscriptionException("file_too_large")

        val boundary = "YamanGroq${UUID.randomUUID().toString().replace("-", "")}"
        val prefix = buildString {
            append("--$boundary\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n$MODEL\r\n")
            append("--$boundary\r\nContent-Disposition: form-data; name=\"response_format\"\r\n\r\njson\r\n")
            append("--$boundary\r\nContent-Disposition: form-data; name=\"temperature\"\r\n\r\n0\r\n")
            append("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.m4a\"\r\n")
            append("Content-Type: audio/mp4\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        val suffix = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setFixedLengthStreamingMode(prefix.size.toLong() + audioFile.length() + suffix.size)
        }

        try {
            connection.outputStream.use { output ->
                output.write(prefix)
                FileInputStream(audioFile).use { input -> input.copyTo(output, BUFFER_SIZE) }
                output.write(suffix)
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                throw GroqTranscriptionException(
                    when (status) {
                        HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> "invalid_api_key"
                        HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> "file_too_large"
                        HTTP_TOO_MANY_REQUESTS -> "quota_exhausted"
                        HttpURLConnection.HTTP_BAD_REQUEST, HttpURLConnection.HTTP_UNSUPPORTED_TYPE -> "request_rejected"
                        else -> "service_unavailable"
                    },
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = runCatching { JSONObject(body).optString("text") }.getOrNull()?.trim().orEmpty()
            if (text.isBlank()) throw GroqTranscriptionException("empty_transcript")
            return text
        } catch (error: GroqTranscriptionException) {
            throw error
        } catch (_: java.net.SocketTimeoutException) {
            throw GroqTranscriptionException("request_timeout")
        } catch (_: IOException) {
            throw GroqTranscriptionException("network_error")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
        const val MODEL = "whisper-large-v3-turbo"
        const val MAX_AUDIO_BYTES = 25_000_000L
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 120_000
        private const val BUFFER_SIZE = 32 * 1024
    }
}
