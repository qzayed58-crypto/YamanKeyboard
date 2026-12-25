package com.yaman.keyboard.voice

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

internal class CloudflareTranscriptionException(val code: String) : IOException(code)

/** Sends one audio file to Cloudflare Workers AI Whisper using an `accountId:apiToken` credential. */
internal class CloudflareTranscriptionClient(
    private val endpointFactory: (String) -> URL = { accountId -> URL(CloudflareTranscriptionProtocol.endpointFor(accountId)) },
) {
    fun transcribe(
        audioFile: File,
        apiKey: String,
        cancellation: GroqTranscriptionCancellation = GroqTranscriptionCancellation(),
    ): String {
        cancellation.throwIfCancelled()
        val credentials = CloudflareTranscriptionProtocol.parseCredentials(apiKey)
            ?: throw CloudflareTranscriptionException("invalid_api_key")
        if (!audioFile.isFile || audioFile.length() <= 0L) throw CloudflareTranscriptionException("empty_audio")
        if (audioFile.length() > MAX_AUDIO_BYTES) throw CloudflareTranscriptionException("file_too_large")

        val endpoint = endpointFactory(credentials.accountId)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer ${credentials.apiToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/octet-stream")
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
                throw CloudflareTranscriptionException(
                    CloudflareTranscriptionProtocol.httpError(status, errorBody),
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = CloudflareTranscriptionProtocol.transcript(body)
            if (text.isNullOrBlank()) throw CloudflareTranscriptionException("empty_transcript")
            cancellation.throwIfCancelled()
            return text
        } catch (error: CloudflareTranscriptionException) {
            throw error
        } catch (error: GroqTranscriptionException) {
            throw CloudflareTranscriptionException(error.code)
        } catch (_: SocketTimeoutException) {
            throw CloudflareTranscriptionException(if (cancellation.isCancelled()) "cancelled" else "request_timeout")
        } catch (_: IOException) {
            throw CloudflareTranscriptionException(
                if (cancellation.isCancelled() || Thread.currentThread().isInterrupted) "cancelled" else "network_error",
            )
        } finally {
            cancellation.detach(connection)
            connection.disconnect()
        }
    }

    companion object {
        const val MODEL = CloudflareTranscriptionProtocol.MODEL
        const val MAX_AUDIO_BYTES = CloudflareTranscriptionProtocol.MAX_AUDIO_BYTES
        const val REQUEST_TIMEOUT_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 120_000
        private const val BUFFER_SIZE = 32 * 1024
    }
}

internal data class CloudflareCredentials(
    val accountId: String,
    val apiToken: String,
)

/** Request/response helpers for Cloudflare Workers AI Whisper transcription. */
internal object CloudflareTranscriptionProtocol {
    const val MODEL = "@cf/openai/whisper"
    const val MAX_AUDIO_BYTES = 25_000_000L
    private const val HTTP_TOO_MANY_REQUESTS = 429

    fun endpointFor(accountId: String): String =
        "https://api.cloudflare.com/client/v4/accounts/${accountId.trim()}/ai/run/$MODEL"

    /** Expects `account_id:api_token` with non-empty segments and no whitespace. */
    fun parseCredentials(rawKey: String): CloudflareCredentials? {
        val trimmed = rawKey.trim()
        val separator = trimmed.indexOf(':')
        if (separator <= 0 || separator >= trimmed.length - 1) return null
        val accountId = trimmed.substring(0, separator).trim()
        val apiToken = trimmed.substring(separator + 1).trim()
        if (accountId.isEmpty() || apiToken.isEmpty()) return null
        if (accountId.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' }) return null
        return CloudflareCredentials(accountId, apiToken)
    }

    fun transcript(response: String): String? = runCatching {
        val root = JSONObject(response)
        val result = root.optJSONObject("result")
        (result?.optString("text") ?: root.optString("text"))
            .trim()
            .takeIf(String::isNotBlank)
    }.getOrNull()

    fun httpError(status: Int, errorBody: String = ""): String = when {
        status == HTTP_TOO_MANY_REQUESTS -> "quota_exhausted"
        status == HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> "file_too_large"
        status == HttpURLConnection.HTTP_UNAUTHORIZED -> "invalid_api_key"
        status == HttpURLConnection.HTTP_FORBIDDEN &&
            (errorBody.contains("quota", ignoreCase = true) || errorBody.contains("neuron", ignoreCase = true)) -> "quota_exhausted"
        status == HttpURLConnection.HTTP_FORBIDDEN -> "invalid_api_key"
        status == HttpURLConnection.HTTP_BAD_REQUEST || status == HttpURLConnection.HTTP_UNSUPPORTED_TYPE -> "request_rejected"
        else -> "service_unavailable"
    }
}
