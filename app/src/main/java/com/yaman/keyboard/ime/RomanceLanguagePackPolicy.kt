package com.yaman.keyboard.ime

internal enum class RomanceLanguagePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DELETING,
    INSTALLED,
    FAILED,
}

/** Stable identifiers, archive layouts, and defensive limits for the optional French/Spanish packs. */
internal object RomanceLanguagePackPolicy {
    const val FRENCH_PACK_ID = "french"
    const val SPANISH_PACK_ID = "spanish"
    const val FRENCH_ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/french-language-pack.zip"
    const val SPANISH_ARCHIVE_URL = "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/spanish-language-pack.zip"
    const val FRENCH_ARCHIVE_BYTES = 685_490L
    const val SPANISH_ARCHIVE_BYTES = 970_139L
    const val FRENCH_ARCHIVE_SHA256 = "ef7768d5d45d853f336a41bf2369f74321316111180c0343dd0ee9f454b93963"
    const val SPANISH_ARCHIVE_SHA256 = "dccfee397d56329d898fd5985dcc71916e8e108d96c4e424db5b79cc23ba7293"

    const val WORD_FILE = "suggestion_words.txt"
    const val INDEX_FILE = "suggestion_index.bin"
    const val PREFIX_HEADS_FILE = "prefix_heads.bin"
    const val MANIFEST_FILE = "manifest.json"
    const val NOTICE_FILE = "NOTICE.txt"
    const val MPL_11_FILE = "MPL-1.1.txt"
    const val MPL_20_FILE = "MPL-2.0.txt"
    const val WORDFREQ_NOTICE_FILE = "wordfreq-NOTICE.md"
    const val CC_LICENSE_FILE = "CC-BY-SA-4.0.txt"
    const val FRENCH_README_FILE = "README_dict_fr.txt"
    const val SPANISH_README_FILE = "README_hunspell_es.txt"
    const val FRENCH_ASSET_DIRECTORY = "language_packs/french"
    const val SPANISH_ASSET_DIRECTORY = "language_packs/spanish"

    const val MAX_ARCHIVE_BYTES = 12_000_000L
    const val MAX_UNCOMPRESSED_BYTES = 40_000_000L
    const val MAX_SUPPORT_FILE_BYTES = 256_000L
    const val MAX_WORD_FILE_BYTES = 12_000_000L
    const val MAX_WORD_ENTRIES = 100_000

    val languages = setOf(Lang.FR, Lang.ES)

    fun packId(language: Lang): String = when (language) {
        Lang.FR -> FRENCH_PACK_ID
        Lang.ES -> SPANISH_PACK_ID
        else -> throw IllegalArgumentException("Not a Romance language pack")
    }

    fun manifestLanguage(language: Lang): String = when (language) {
        Lang.FR -> "french"
        Lang.ES -> "spanish"
        else -> throw IllegalArgumentException("Not a Romance language pack")
    }

    fun archiveUrl(language: Lang): String = when (language) {
        Lang.FR -> FRENCH_ARCHIVE_URL
        Lang.ES -> SPANISH_ARCHIVE_URL
        else -> throw IllegalArgumentException("Not a Romance language pack")
    }

    fun readmeFile(language: Lang): String = when (language) {
        Lang.FR -> FRENCH_README_FILE
        Lang.ES -> SPANISH_README_FILE
        else -> throw IllegalArgumentException("Not a Romance language pack")
    }

    fun assetDirectory(language: Lang): String = when (language) {
        Lang.FR -> FRENCH_ASSET_DIRECTORY
        Lang.ES -> SPANISH_ASSET_DIRECTORY
        else -> throw IllegalArgumentException("Not a Romance language pack")
    }

    fun entryNames(language: Lang): Set<String> = setOf(
        WORD_FILE,
        INDEX_FILE,
        PREFIX_HEADS_FILE,
        MANIFEST_FILE,
        NOTICE_FILE,
        MPL_11_FILE,
        MPL_20_FILE,
        WORDFREQ_NOTICE_FILE,
        CC_LICENSE_FILE,
        readmeFile(language),
    )

    fun manifestDataNames(language: Lang): Set<String> = entryNames(language) - MANIFEST_FILE

    fun supportFiles(language: Lang): Set<String> = entryNames(language) - setOf(
        WORD_FILE, INDEX_FILE, PREFIX_HEADS_FILE, MANIFEST_FILE,
    )
}
