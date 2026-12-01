package com.yaman.keyboard.ime

import java.security.MessageDigest

internal enum class IndonesianLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

/** Stable identifiers and byte-level checks for the separately downloaded Indonesian pack. */
internal object IndonesianLanguagePackPolicy {
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/indonesian-language-pack.zip"
    const val ARCHIVE_SHA256 = "76fba97d2505537acbd56d57db3a1faf53afc82fd1e0929de18f7b15abd8ab93"
    const val LEMMA_FILE = "indonesian_lemmas_expanded.txt"
    const val SUGGESTIONS_FILE = "indonesian_suggestions_expanded.txt"
    const val NOTICE_FILE = "NOTICE.txt"
    const val LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val MANIFEST_FILE = "manifest.json"
    const val LEMMA_COUNT = 70_383
    const val SUGGESTION_COUNT = 81_031
    const val LEMMA_BYTES = 717_973L
    const val SUGGESTION_BYTES = 821_820L
    const val LEMMA_SHA256 = "ceb88191a4a32f148cfe7abb6b816548f595bf33008a251d54e11a9011fa2ee5"
    const val SUGGESTION_SHA256 = "63e4ecbb81c6a39a5ccfe9ddd6468b447074696a91f78cc950423cb1422905e8"
    const val NOTICE_BYTES = 1_775L
    const val LICENSE_BYTES = 20_137L
    const val MANIFEST_BYTES = 2_223L
    const val NOTICE_SHA256 = "cab8aabb9f741ecc026e8c8895f6ecc1dc1f03ca9b433b20f4c919f532ab3036"
    const val LICENSE_SHA256 = "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2"
    const val MANIFEST_SHA256 = "803bd1d38eb55622185e1ad571bc19dced4d47d43932e7e4c17e5b913643111b"
    const val MAX_ARCHIVE_BYTES = 800_000L
    const val MAX_UNCOMPRESSED_BYTES = 2_000_000L

    fun availableLanguageIds(
        turkishInstalled: Boolean,
        indonesianInstalled: Boolean,
        chineseInstalled: Boolean = false,
        koreanInstalled: Boolean = false,
        japaneseInstalled: Boolean = false,
        frenchInstalled: Boolean = false,
        spanishInstalled: Boolean = false,
    ): List<String> =
        listOf(Lang.EN.id, Lang.AR.id) + buildList {
            if (turkishInstalled) add(Lang.TR.id)
            if (indonesianInstalled) add(Lang.ID.id)
            if (chineseInstalled) add(Lang.ZH.id)
            if (koreanInstalled) add(Lang.KO.id)
            if (japaneseInstalled) add(Lang.JA.id)
            if (frenchInstalled) add(Lang.FR.id)
            if (spanishInstalled) add(Lang.ES.id)
        }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    fun matchesPinnedFile(bytes: ByteArray, expectedBytes: Long, expectedSha256: String): Boolean =
        bytes.size.toLong() == expectedBytes && sha256(bytes) == expectedSha256

    /** Validates the exact distributed bytes, line count, uniqueness, and Indonesian word shape. */
    fun verifiedWords(bytes: ByteArray, expectedCount: Int, expectedSha256: String): List<String> {
        require(sha256(bytes) == expectedSha256) { "Indonesian vocabulary checksum mismatch" }
        val text = bytes.toString(Charsets.UTF_8)
        require(text.endsWith("\n")) { "Indonesian vocabulary is missing its final line ending" }
        val words = text.dropLast(1).split('\n')
        require(words.size == expectedCount) { "Unexpected Indonesian vocabulary entry count" }
        require(words.toSet().size == expectedCount) { "Indonesian vocabulary contains duplicate entries" }
        require(words.all { it == it.trim() && isLearnableSuggestionWord(it, Lang.ID) }) {
            "Indonesian vocabulary contains an invalid entry"
        }
        return words
    }
}
