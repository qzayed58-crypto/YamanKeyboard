package com.yaman.keyboard.ime

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class LanguagePackRelease(
    val archiveSha256: String,
    val manifestSha256: String,
    val archiveBytes: Long,
)

/** Fetches the public index used both for first downloads and automatic updates. */
internal object LanguagePackUpdateIndex {
    private const val INDEX_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/language-packs.json"
    private const val MAX_INDEX_BYTES = 32_000
    private val sha256Pattern = Regex("[0-9a-f]{64}")

    fun fetch(packId: String): LanguagePackRelease {
        require(packId in setOf("turkish", "indonesian", "chinese", "korean", "japanese", "french", "spanish")) {
            "Unknown language pack"
        }
        val connection = (URL(INDEX_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            useCaches = false
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Accept", "application/json")
        }
        val bytes = try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw IOException("Language-pack index download failed")
            if (connection.contentLengthLong > MAX_INDEX_BYTES) throw IOException("Language-pack index is too large")
            val result = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_INDEX_BYTES) throw IOException("Language-pack index is too large")
                    result.write(buffer, 0, count)
                }
            }
            result.toByteArray()
        } finally {
            connection.disconnect()
        }
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("schema") == 1) { "Unsupported language-pack index schema" }
        val pack = root.getJSONObject("packs").getJSONObject(packId)
        val archive = pack.getString("archive_sha256")
        val manifest = pack.getString("manifest_sha256")
        val archiveBytes = pack.getLong("archive_bytes")
        require(sha256Pattern.matches(archive) && sha256Pattern.matches(manifest)) { "Invalid language-pack update checksum" }
        require(archiveBytes > 0L) { "Invalid language-pack archive size" }
        return LanguagePackRelease(archive, manifest, archiveBytes)
    }

    fun needsUpdate(installedManifestSha256: String?, release: LanguagePackRelease): Boolean =
        installedManifestSha256 != release.manifestSha256
}

internal object LanguagePackArchiveSizePolicy {
    fun validateDeclaration(
        expectedArchiveBytes: Long,
        contentLength: Long,
        maxArchiveBytes: Long,
        packName: String,
    ) {
        if (expectedArchiveBytes <= 0L || expectedArchiveBytes > maxArchiveBytes ||
            contentLength > maxArchiveBytes ||
            (contentLength > 0L && contentLength != expectedArchiveBytes)
        ) {
            throw IOException("$packName pack archive size is invalid")
        }
    }

    fun validateNotTooLong(receivedBytes: Long, expectedArchiveBytes: Long, packName: String) {
        if (receivedBytes > expectedArchiveBytes) {
            throw IOException("$packName pack archive exceeds its indexed size")
        }
    }

    fun validateDownloaded(receivedBytes: Long, expectedArchiveBytes: Long, packName: String) {
        if (receivedBytes != expectedArchiveBytes) {
            throw IOException("$packName pack archive size mismatch")
        }
    }
}
