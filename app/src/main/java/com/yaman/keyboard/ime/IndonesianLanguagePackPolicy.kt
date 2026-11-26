package com.yaman.keyboard.ime

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

internal enum class IndonesianLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    INSTALLED,
    FAILED,
}

/** Pinned, optional Indonesian vocabulary pack; entries retain source order and include hyphenated forms. */
internal object IndonesianLanguagePackPolicy {
    const val PACK_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard/main/packs/indonesian_suggestions_81031.txt"
    const val SUGGESTIONS_FILE = "indonesian_suggestions_81031.txt"
    const val ENTRY_COUNT = 81_031
    const val FILE_BYTES = 821_820L
    const val FILE_SHA256 = "63e4ecbb81c6a39a5ccfe9ddd6468b447074696a91f78cc950423cb1422905e8"
    const val MAX_PACK_BYTES = 1_000_000L

    private val entryRegex = Regex("[\\p{L}][\\p{L}\\p{M}'’]*(?:-[\\p{L}][\\p{L}\\p{M}'’]*)*")

    fun availableLanguageIds(indonesianInstalled: Boolean): List<String> =
        if (indonesianInstalled) listOf(Lang.ID.id) else emptyList()

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    fun matchesPinnedFile(bytes: ByteArray): Boolean =
        bytes.size.toLong() == FILE_BYTES && sha256(bytes) == FILE_SHA256

    /** Verifies exact bytes, strict UTF-8, ordering-preserving line shape, uniqueness, and Indonesian forms. */
    fun verifiedWords(
        bytes: ByteArray,
        expectedCount: Int = ENTRY_COUNT,
        expectedSha256: String = FILE_SHA256,
        expectedBytes: Long = FILE_BYTES,
    ): List<String> {
        require(bytes.size.toLong() == expectedBytes) { "Unexpected Indonesian vocabulary size" }
        require(sha256(bytes) == expectedSha256) { "Indonesian vocabulary checksum mismatch" }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
        require(text.endsWith("\n")) { "Indonesian vocabulary is missing its final line ending" }
        val words = text.dropLast(1).split('\n')
        require(words.size == expectedCount) { "Unexpected Indonesian vocabulary entry count" }
        require(words.toSet().size == expectedCount) { "Indonesian vocabulary contains duplicate entries" }
        require(words.all { it == it.trim() && isIndonesianPackEntry(it) }) {
            "Indonesian vocabulary contains an invalid entry"
        }
        return words
    }

    private fun isIndonesianPackEntry(word: String): Boolean =
        entryRegex.matches(word) && word.split('-').all { isLearnableSuggestionWord(it, Lang.ID) }
}
