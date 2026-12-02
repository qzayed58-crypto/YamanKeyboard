package com.yaman.keyboard.ime

import java.security.MessageDigest

/** Stable identifiers and integrity helpers for the bundled Chinese Pinyin data. */
internal object ChineseLanguagePackPolicy {
    const val ASSET_DIRECTORY = "language_packs/chinese"
    const val LANGUAGE_NAME = "Chinese (Simplified)"
    const val WORDS_FILE = "chinese_words.txt"
    const val PINYIN_FILE = "chinese_pinyin.tsv"
    const val NOTICE_FILE = "NOTICE.txt"
    const val LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val UNICODE_LICENSE_FILE = "LICENSE-UNICODE-3.0.txt"
    const val MANIFEST_FILE = "manifest.json"
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
