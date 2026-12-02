package com.yaman.keyboard.ime

/** Stable identifiers, bundled asset layouts, and local-data limits for French/Spanish. */
internal object RomanceLanguagePackPolicy {
    const val FRENCH_PACK_ID = "french"
    const val SPANISH_PACK_ID = "spanish"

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
