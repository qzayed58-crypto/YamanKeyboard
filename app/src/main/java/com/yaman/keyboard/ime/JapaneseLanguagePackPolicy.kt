package com.yaman.keyboard.ime

internal enum class JapaneseLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

/** Checksums, source files, and size limits for the optional Japanese Romaji pack. */
internal object JapaneseLanguagePackPolicy {
    const val PACK_ID = "japanese"
    const val ASSET_DIRECTORY = "language_packs/japanese"
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/japanese-language-pack.zip"
    const val ARCHIVE_SHA256 = "1452c12fe4833b2032652fd0ae53f6ba587699396c40a9e942e0a9790ea68823"
    const val ARCHIVE_BYTES = 341_751L
    const val LANGUAGE_NAME = "Japanese (日本語, Romaji/Hiragana input)"
    const val WORD_FILE = "japanese_words.txt"
    const val WORD_COUNT = 23_036
    const val WORD_BYTES = 221_432L
    const val WORD_SHA256 = "3923b65c14450ecfad385a920b712d4f0f8ce4d0c07ef48136b3932c9b1b1b71"
    const val READINGS_FILE = "japanese_readings.tsv"
    const val READING_COUNT = 23_285
    const val READINGS_BYTES = 537_646L
    const val READINGS_SHA256 = "e944783b139082426f828ae0dd0dfe168ee8dd9a61bd8523c7f52eaafda6fdcd"
    const val NOTICE_FILE = "NOTICE.txt"
    const val NOTICE_BYTES = 1_404L
    const val NOTICE_SHA256 = "27852ef8158e96ef0de83137cf10a1c112f4e8fb0ea12b4508a55c5bcd0a5d3c"
    const val ATTRIBUTION_FILE = "SOURCE-ATTRIBUTION.md"
    const val ATTRIBUTION_BYTES = 14_634L
    const val ATTRIBUTION_SHA256 = "fb3f78488fa08fb1753e1a47fc6e765bee3d0c15472f28e76e6cab4a685781cb"
    const val JM_DICT_LICENSE_FILE = "LICENSE-JMDICT.txt"
    const val JM_DICT_LICENSE_BYTES = 10_198L
    const val JM_DICT_LICENSE_SHA256 = "486964fd7c4cb3f87ee6b1b7bf5b95cc89124bf7c449fa4c672171c610309895"
    const val CC_LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val CC_LICENSE_BYTES = 20_137L
    const val CC_LICENSE_SHA256 = "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2"
    const val MANIFEST_FILE = "manifest.json"
    const val MANIFEST_BYTES = 2_630L
    const val MANIFEST_SHA256 = "d1e612f19569fcc23cf4f3da022cb020201e0eed34f1e1c17c2cb0573fcd1187"
    const val MAX_ARCHIVE_BYTES = 600_000L
    const val MAX_UNCOMPRESSED_BYTES = 1_200_000L
    const val MAX_READINGS_FILE_BYTES = 1_000_000L
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    val supportFiles: Set<String> = setOf(
        NOTICE_FILE,
        ATTRIBUTION_FILE,
        JM_DICT_LICENSE_FILE,
        CC_LICENSE_FILE,
    )
    val entryNames: Set<String> = setOf(WORD_FILE, READINGS_FILE, MANIFEST_FILE) + supportFiles
}
