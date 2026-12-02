package com.yaman.keyboard.ime

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.MessageDigest

internal data class LanguagePackManifestFile(
    val entries: Int,
    val bytes: Long?,
    val sha256: String,
)

internal data class LanguagePackManifest(
    val language: String,
    val files: Map<String, LanguagePackManifestFile>,
)

/** Validates bundled language-data manifests and their source word files. */
internal object LanguagePackManifestPolicy {
    private val SHA256 = Regex("[0-9a-f]{64}")
    private const val MAX_WORD_FILE_BYTES = 12_000_000L
    private const val MAX_PACK_FILE_BYTES = 20_000_000L
    private const val MAX_WORD_ENTRIES = 1_000_000

    private fun isValidWordEntry(word: String, language: Lang): Boolean =
        if (language == Lang.ZH) isSingleHanCharacter(word) else isLearnableSuggestionWord(word, language)

    fun parse(
        bytes: ByteArray,
        expectedLanguage: String,
        acceptedWordFileSets: List<Set<String>>,
    ): LanguagePackManifest {
        require(bytes.isNotEmpty() && bytes.size <= 64_000) { "Invalid language-pack manifest size" }
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        val language = root.getString("language")
        require(language == expectedLanguage) { "Unexpected language-pack language" }
        val filesJson = root.getJSONObject("files")
        val names = linkedSetOf<String>()
        val files = linkedMapOf<String, LanguagePackManifestFile>()
        val keys = filesJson.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            require(name.matches(Regex("[A-Za-z0-9._-]{1,120}"))) { "Invalid language-pack file name" }
            require(names.add(name)) { "Duplicate language-pack manifest entry" }
            val item = filesJson.getJSONObject(name)
            val count = item.getInt("entries")
            val digest = item.getString("sha256")
            val fileBytes = if (item.has("bytes") && !item.isNull("bytes")) item.getLong("bytes") else null
            require(count in 1..MAX_WORD_ENTRIES) { "Invalid language-pack entry count" }
            require(SHA256.matches(digest)) { "Invalid language-pack file checksum" }
            require(fileBytes == null || fileBytes in 1..MAX_PACK_FILE_BYTES) { "Invalid language-pack file size" }
            files[name] = LanguagePackManifestFile(count, fileBytes, digest)
        }
        require(acceptedWordFileSets.any { it == names }) { "Unexpected language-pack word files" }
        return LanguagePackManifest(language, files)
    }

    fun verifyWordFile(bytes: ByteArray, spec: LanguagePackManifestFile, language: Lang): List<String> {
        require(bytes.isNotEmpty() && bytes.size <= MAX_WORD_FILE_BYTES) { "Invalid language-pack word-file size" }
        require(spec.bytes == null || bytes.size.toLong() == spec.bytes) { "Language-pack word-file size mismatch" }
        require(sha256(bytes) == spec.sha256) { "Language-pack word-file checksum mismatch" }
        val text = bytes.toString(Charsets.UTF_8)
        require(text.endsWith("\n")) { "Language-pack word file is missing its final line ending" }
        val words = text.dropLast(1).split('\n')
        require(words.size == spec.entries) { "Language-pack word count mismatch" }
        require(words.toSet().size == spec.entries) { "Language-pack word file contains duplicates" }
        require(words.all { it.isNotBlank() && it == it.trim() && isValidWordEntry(it, language) }) {
            "Language-pack word file contains an invalid entry"
        }
        return words
    }

    fun verifyWordFileContents(
        bytes: ByteArray,
        spec: LanguagePackManifestFile,
        language: Lang,
        requireUniqueEntries: Boolean = true,
    ) {
        require(bytes.isNotEmpty() && bytes.size <= MAX_WORD_FILE_BYTES) { "Invalid language-pack word-file size" }
        require(spec.bytes == null || bytes.size.toLong() == spec.bytes) { "Language-pack word-file size mismatch" }
        require(sha256(bytes) == spec.sha256) { "Language-pack word-file checksum mismatch" }
        require(bytes.last() == '\n'.code.toByte()) { "Language-pack word file is missing its final line ending" }
        val lineCount = ByteArrayInputStream(bytes).bufferedReader(Charsets.UTF_8).useLines { lines ->
            val seen = if (requireUniqueEntries) hashSetOf<String>() else null
            var count = 0
            lines.forEach { word ->
                require(word.isNotBlank() && word == word.trim() && isValidWordEntry(word, language)) {
                    "Language-pack word file contains an invalid entry"
                }
                require(seen == null || seen.add(word)) { "Language-pack word file contains duplicates" }
                count++
            }
            count
        }
        require(lineCount == spec.entries) { "Language-pack word count mismatch" }
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
