package com.yaman.keyboard.ime

import java.security.MessageDigest

internal enum class TurkishLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

/** Stable identifiers and byte-level checks for the separately downloaded Turkish pack. */
internal object TurkishLanguagePackPolicy {
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/turkish-language-pack.zip"
    const val ARCHIVE_SHA256 = "5e72c9a7e8cb2ca8a3866c9e1340cf339fa4a703153c74a083b9a2dd968d1448"
    const val LEMMA_FILE = "turkish_lemmas_expanded.txt"
    const val SUGGESTIONS_FILE = "turkish_suggestions_expanded.txt"
    const val NOTICE_FILE = "NOTICE.txt"
    const val LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val TRMORPH_LICENSE_FILE = "LICENSE-TRMORPH-MIT.txt"
    const val UNICODE_LICENSE_FILE = "LICENSE-UNICODE-V3.txt"
    const val MANIFEST_FILE = "manifest.json"
    const val LEMMA_COUNT = 84_657
    const val SUGGESTION_COUNT = 420_318
    const val LEMMA_BYTES = 798_390L
    const val SUGGESTION_BYTES = 5_184_463L
    const val LEMMA_SHA256 = "f96e9c116ef6918e437b57f7a0a6ce8e0d3074e8676290304f22e39b03474493"
    const val SUGGESTION_SHA256 = "95a547759c522ba40294b99f45d69ac47611732237563ea78c002139a0fd6616"
    const val NOTICE_BYTES = 3_173L
    const val LICENSE_BYTES = 20_137L
    const val TRMORPH_LICENSE_BYTES = 1_089L
    const val UNICODE_LICENSE_BYTES = 2_033L
    const val MANIFEST_BYTES = 3_187L
    const val NOTICE_SHA256 = "690b8d66b70b5c1e598ae899a6adf3dff98964e658cb4168a764b9ed8f3bffb1"
    const val LICENSE_SHA256 = "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2"
    const val TRMORPH_LICENSE_SHA256 = "c180279f52c13aa9df7a6487b5d70f0b544d8c2b6ee9a270fadee00a27ebd897"
    const val UNICODE_LICENSE_SHA256 = "b4c0ae8ef04f7059f96ce5bbe0467f9fe6f6d81bbe13517701dfeb961fb4d0b6"
    const val MANIFEST_SHA256 = "21a0c704d453bdfbca553edc225801c518c8d46ec9586c99b98ae1871d7f7794"
    const val MAX_ARCHIVE_BYTES = 2_000_000L
    const val MAX_UNCOMPRESSED_BYTES = 6_500_000L

    fun availableLanguageIds(
        turkishInstalled: Boolean,
        indonesianInstalled: Boolean = false,
        chineseInstalled: Boolean = false,
        koreanInstalled: Boolean = false,
    ): List<String> = listOf(Lang.EN.id, Lang.AR.id) + buildList {
        if (turkishInstalled) add(Lang.TR.id)
        if (indonesianInstalled) add(Lang.ID.id)
        if (chineseInstalled) add(Lang.ZH.id)
        if (koreanInstalled) add(Lang.KO.id)
    }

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
