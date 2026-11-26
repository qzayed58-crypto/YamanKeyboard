package com.yaman.keyboard.ime

import java.security.MessageDigest

internal enum class TurkishLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    INSTALLED,
    FAILED,
}

/** Stable identifiers and byte-level checks for the separately downloaded Turkish pack. */
internal object TurkishLanguagePackPolicy {
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/turkish-language-pack.zip"
    const val ARCHIVE_SHA256 = "547d43483a79dfb88c8af1c519c7303451cfc41e7950300b1b43e65360a34df5"
    const val LEMMA_FILE = "turkish_lemmas_10000.txt"
    const val SUGGESTIONS_FILE = "turkish_suggestions_10000.txt"
    const val NOTICE_FILE = "NOTICE.txt"
    const val LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val MANIFEST_FILE = "manifest.json"
    const val LEMMA_COUNT = 10_000
    const val SUGGESTION_COUNT = 48_524
    const val LEMMA_BYTES = 72_533L
    const val SUGGESTION_BYTES = 486_971L
    const val LEMMA_SHA256 = "cbc06a3cbdb53cf93e0a9236b601e3c202b089f0742a55153f8e4c38bd666bcc"
    const val SUGGESTION_SHA256 = "28e4ae318befbf5dc7b253347f865e61d3db1dc5fa14130666d8b7463341d2ad"
    const val NOTICE_BYTES = 767L
    const val LICENSE_BYTES = 20_137L
    const val MANIFEST_BYTES = 729L
    const val NOTICE_SHA256 = "d17cb5d0b502bc906b73dd7eb0eacd608a363d9fd015023f080455a98ae4c641"
    const val LICENSE_SHA256 = "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2"
    const val MANIFEST_SHA256 = "983e20dbf16042326537f5384535cfc2577a1802cf33d9db31b9b562f0b2751b"
    const val MAX_ARCHIVE_BYTES = 2_000_000L
    const val MAX_UNCOMPRESSED_BYTES = 1_000_000L

    fun availableLanguageIds(turkishInstalled: Boolean): List<String> =
        listOf(Lang.EN.id, Lang.AR.id) + if (turkishInstalled) listOf(Lang.TR.id) else emptyList()

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    fun matchesPinnedFile(bytes: ByteArray, expectedBytes: Long, expectedSha256: String): Boolean =
        bytes.size.toLong() == expectedBytes && sha256(bytes) == expectedSha256

    /** Validates the exact distributed bytes, line count, uniqueness, and Turkish word shape. */
    fun verifiedWords(bytes: ByteArray, expectedCount: Int, expectedSha256: String): List<String> {
        require(sha256(bytes) == expectedSha256) { "Turkish vocabulary checksum mismatch" }
        val text = bytes.toString(Charsets.UTF_8)
        require(text.endsWith("\n")) { "Turkish vocabulary is missing its final line ending" }
        val words = text.dropLast(1).split('\n')
        require(words.size == expectedCount) { "Unexpected Turkish vocabulary entry count" }
        require(words.toSet().size == expectedCount) { "Turkish vocabulary contains duplicate entries" }
        require(words.all { it == it.trim() && isLearnableSuggestionWord(it, Lang.TR) }) {
            "Turkish vocabulary contains an invalid entry"
        }
        return words
    }
}
