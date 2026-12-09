package com.yaman.keyboard.ime

/** Checksums, source files, and local data limits for bundled Japanese Romaji suggestions. */
internal object JapaneseLanguagePackPolicy {
    const val PACK_ID = "japanese"
    const val ASSET_DIRECTORY = "language_packs/japanese"
    const val LANGUAGE_NAME = "Japanese (日本語, Hiragana input; whole-word orthography suggestions)"
    const val WORD_FILE = "japanese_words.txt"
    const val WORD_COUNT = 50_000
    const val WORD_BYTES = 437_558L
    const val WORD_SHA256 = "a1e1029551c9e39a2885d1a5e0b48af7e025660832ce53dd0b87eae814954fdf"
    const val READINGS_FILE = "japanese_readings.tsv"
    const val READING_COUNT = 58_062
    const val READINGS_BYTES = 1_286_535L
    const val READINGS_SHA256 = "c34bc13d103fc2bf26cbb40a9abb9c19694c8b5ef7ec1babaa77aca31d89c679"
    const val INFLECTION_SURFACE_COUNT = 20_000
    const val INFLECTION_READING_PAIR_COUNT = 20_057
    const val INDEX_ARCHIVE_FILE = "suggestions.bin.gz"
    const val INDEX_RECORD_COUNT = 78_119
    const val INDEX_ARCHIVE_BYTES = 1_966_378L
    const val INDEX_ARCHIVE_SHA256 = "3eea20c7461957cf507f2e5a570f262ce33cd3ccd49707a91251c41a76ecb7aa"
    const val INDEX_UNCOMPRESSED_BYTES = 4_245_213L
    const val INDEX_UNCOMPRESSED_SHA256 = "67dddbd3a6d4077067c46df38157e8e21f27bad7e3ac8cdde6e36f769fb0629a"
    const val NOTICE_FILE = "NOTICE.txt"
    const val NOTICE_BYTES = 2_467L
    const val NOTICE_SHA256 = "8d56a129904d08f4c2cf17e94863e47e092bac6ad657bf3f09b2087ea45f9e6c"
    const val ATTRIBUTION_FILE = "SOURCE-ATTRIBUTION.md"
    const val ATTRIBUTION_BYTES = 4_376L
    const val ATTRIBUTION_SHA256 = "25b4bc16e9eb76e9ee67ab382751eb1ec35ff2021684bb7d3b46c80adbdf38b0"
    const val JM_DICT_LICENSE_FILE = "LICENSE-JMDICT.txt"
    const val JM_DICT_LICENSE_BYTES = 1_454L
    const val JM_DICT_LICENSE_SHA256 = "d8b24a4a403b6123776c32d8bebb8e7edd0946eed343af143e531838f9fe9248"
    const val CC_LICENSE_FILE = "LICENSE-CC-BY-SA-4.0.txt"
    const val CC_LICENSE_BYTES = 20_137L
    const val CC_LICENSE_SHA256 = "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2"
    const val CC_BY_LICENSE_FILE = "LICENSE-CC-BY-4.0.txt"
    const val WORDFREQ_NOTICE_FILE = "NOTICE-WORDFREQ.md"
    const val WORDFREQ_LICENSE_FILE = "LICENSE-WORDFREQ-APACHE-2.0.txt"
    const val CC_BY_LICENSE_BYTES = 18_657L
    const val CC_BY_LICENSE_SHA256 = "9ba9550ad48438d0836ddab3da480b3b69ffa0aac7b7878b5a0039e7ab429411"
    const val WORDFREQ_NOTICE_BYTES = 3_011L
    const val WORDFREQ_NOTICE_SHA256 = "487dafca805d4ca20f4e3038e26204dbc898d447e5b62a7fa5032c2c57584036"
    const val WORDFREQ_LICENSE_BYTES = 775L
    const val WORDFREQ_LICENSE_SHA256 = "6ef0b6c11d3b5e0c3089e39b52dbd438cc57fba88200574812d82ff4bc01d62f"
    const val MANIFEST_FILE = "manifest.json"
    const val MANIFEST_BYTES = 12_269L
    const val MANIFEST_SHA256 = "a404f32b111608c275801539656d939b2cdc2989d2b46cc6b87526cb017c7399"
    const val MAX_READINGS_FILE_BYTES = 3_000_000L
    const val MAX_SUPPORT_FILE_BYTES = 256_000L

    val supportFiles: Set<String> = setOf(
        NOTICE_FILE,
        ATTRIBUTION_FILE,
        JM_DICT_LICENSE_FILE,
        CC_LICENSE_FILE,
        CC_BY_LICENSE_FILE,
        WORDFREQ_NOTICE_FILE,
        WORDFREQ_LICENSE_FILE,
    )
    val entryNames: Set<String> = setOf(WORD_FILE, READINGS_FILE, INDEX_ARCHIVE_FILE, MANIFEST_FILE) + supportFiles
}
