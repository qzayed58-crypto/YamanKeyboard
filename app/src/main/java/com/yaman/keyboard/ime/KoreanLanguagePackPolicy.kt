package com.yaman.keyboard.ime

/** Checksums and local data limits for the bundled Korean Hangul suggestions. */
internal object KoreanLanguagePackPolicy {
    const val PACK_ID = "korean"
    const val ASSET_DIRECTORY = "language_packs/korean"
    const val LANGUAGE_NAME = "Korean (한국어, Hangul)"
    const val WORD_FILE = "korean_suggestions.txt"
    const val WORD_COUNT = 79_358
    const val WORD_BYTES = 838_583L
    const val WORD_SHA256 = "dc90687fb1b1a9cbaf7ae50a286dbd10ecb2a94caa9451c71c93d5f6710c21b0"
    const val NOTICE_FILE = "NOTICE.txt"
    const val NOTICE_BYTES = 1_041L
    const val NOTICE_SHA256 = "cf060e28fe8e497aaa9745374243d15125fded7145b3a10118b4a400bd23986f"
    const val SOURCE_README_FILE = "SOURCE-README.txt"
    const val SOURCE_README_BYTES = 4_096L
    const val SOURCE_README_SHA256 = "a2dfc9482d75b745d074bb4acbe23e533b1ca2b5c5adeca6ec331b117d86a30c"
    const val LICENSE_FILE = "LICENSE-CC-BY-4.0.txt"
    const val LICENSE_BYTES = 18_657L
    const val LICENSE_SHA256 = "9ba9550ad48438d0836ddab3da480b3b69ffa0aac7b7878b5a0039e7ab429411"
    const val MANIFEST_FILE = "manifest.json"
    const val MANIFEST_BYTES = 1_640L
    const val MANIFEST_SHA256 = "c970f6d44a9a5892cddc961dd9c5ae7a0a8d8d83f097b20519255c6089010fff"
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    val entryNames: Set<String> = setOf(WORD_FILE, NOTICE_FILE, SOURCE_README_FILE, LICENSE_FILE, MANIFEST_FILE)
}
