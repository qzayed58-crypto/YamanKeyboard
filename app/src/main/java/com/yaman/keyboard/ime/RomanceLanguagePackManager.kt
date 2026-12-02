package com.yaman.keyboard.ime

import android.content.Context

/** Opens the French and Spanish suggestion dictionaries directly from APK assets. */
internal object RomanceLanguagePackManager {
    fun readBundledSuggestionDictionary(context: Context, language: Lang): RomanceSuggestionDictionary? {
        if (language !in RomanceLanguagePackPolicy.languages) return null
        return runCatching {
            val prefix = RomanceLanguagePackPolicy.assetDirectory(language)
            val manifestBytes = context.assets.open("$prefix/${RomanceLanguagePackPolicy.MANIFEST_FILE}").use { it.readBytes() }
            val manifest = LanguagePackManifestPolicy.parse(manifestBytes,
                RomanceLanguagePackPolicy.manifestLanguage(language), listOf(RomanceLanguagePackPolicy.manifestDataNames(language)))
            val count = manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries
            RomanceSuggestionDictionary.openAssets(context.assets, prefix, language, count, ArabicWordExclusionPolicyProvider.current())
        }.getOrNull()
    }
}
