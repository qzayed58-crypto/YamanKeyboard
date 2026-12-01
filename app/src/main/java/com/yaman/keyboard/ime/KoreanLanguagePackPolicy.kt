package com.yaman.keyboard.ime

/** Checksums and limits for the separately downloaded Korean Hangul suggestion pack. */
internal enum class KoreanLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

internal object KoreanLanguagePackPolicy {
    const val PACK_ID = "korean"
    const val ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/korean-language-pack.zip"
    const val ASSET_DIRECTORY = "language_packs/korean"
    const val ARCHIVE_SHA256 = "7d86507c650f5035cfa2f65f7621353b72d6599eac0925f9f6c76345d4bcbfa7"
    const val ARCHIVE_BYTES = 403_408L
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
    const val MAX_ARCHIVE_BYTES = 1_000_000L
    const val MAX_UNCOMPRESSED_BYTES = 1_200_000L
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    val entryNames: Set<String> = setOf(WORD_FILE, NOTICE_FILE, SOURCE_README_FILE, LICENSE_FILE, MANIFEST_FILE)

    fun availableLanguageIds(
        turkishInstalled: Boolean = false,
        indonesianInstalled: Boolean = false,
        chineseInstalled: Boolean = false,
        koreanInstalled: Boolean = false,
        japaneseInstalled: Boolean = false,
    ): List<String> = listOf(Lang.EN.id, Lang.AR.id) + buildList {
        if (turkishInstalled) add(Lang.TR.id)
        if (indonesianInstalled) add(Lang.ID.id)
        if (chineseInstalled) add(Lang.ZH.id)
        if (koreanInstalled) add(Lang.KO.id)
        if (japaneseInstalled) add(Lang.JA.id)
    }
}
