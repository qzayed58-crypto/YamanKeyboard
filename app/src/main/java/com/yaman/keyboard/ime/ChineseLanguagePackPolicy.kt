package com.yaman.keyboard.ime

import java.security.MessageDigest

internal enum class ChineseLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

/** Stable identifiers and limits for the separately downloaded Chinese Pinyin pack. */
internal object ChineseLanguagePackPolicy {
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/chinese-language-pack.zip"
    const val ASSET_DIRECTORY = "language_packs/chinese"
    const val LANGUAGE_NAME = "Chinese (Simplified and Traditional)"
    const val WORDS_FILE = "chinese_words.txt"
    const val PINYIN_FILE = "chinese_pinyin.tsv"
    const val NOTICE_FILE = "NOTICE.txt"
    const val LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val MANIFEST_FILE = "manifest.json"
    const val MAX_ARCHIVE_BYTES = 8_000_000L
    const val MAX_UNCOMPRESSED_BYTES = 8_000_000L
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    fun availableLanguageIds(
        turkishInstalled: Boolean,
        indonesianInstalled: Boolean,
        chineseInstalled: Boolean,
        koreanInstalled: Boolean = false,
    ): List<String> = listOf(Lang.EN.id, Lang.AR.id) + buildList {
        if (turkishInstalled) add(Lang.TR.id)
        if (indonesianInstalled) add(Lang.ID.id)
        if (chineseInstalled) add(Lang.ZH.id)
        if (koreanInstalled) add(Lang.KO.id)
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
