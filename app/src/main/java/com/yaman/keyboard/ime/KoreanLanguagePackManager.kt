package com.yaman.keyboard.ime

import android.content.Context

/** Offline reader for Korean assets bundled in the APK. */
internal object KoreanLanguagePackManager {
    fun readBundledSuggestions(context: Context): List<String> = runCatching {
        fun asset(name: String) = context.assets.open("${KoreanLanguagePackPolicy.ASSET_DIRECTORY}/$name").use { it.readBytes() }
        val manifestBytes = asset(KoreanLanguagePackPolicy.MANIFEST_FILE)
        val manifest = LanguagePackManifestPolicy.parse(manifestBytes, KoreanLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(KoreanLanguagePackPolicy.WORD_FILE)))
        val words = LanguagePackManifestPolicy.verifyWordFile(asset(KoreanLanguagePackPolicy.WORD_FILE), manifest.files.getValue(KoreanLanguagePackPolicy.WORD_FILE), Lang.KO)
        val licenses = org.json.JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
        val support = setOf(KoreanLanguagePackPolicy.NOTICE_FILE, KoreanLanguagePackPolicy.SOURCE_README_FILE, KoreanLanguagePackPolicy.LICENSE_FILE)
        require(licenses.length() == support.size && support.all(licenses::has))
        support.forEach { name ->
            val bytes = asset(name); val spec = licenses.getJSONObject(name)
            require(bytes.size in 1..KoreanLanguagePackPolicy.MAX_SUPPORT_FILE_BYTES.toInt())
            require(bytes.size.toLong() == spec.getLong("bytes") && LanguagePackManifestPolicy.sha256(bytes) == spec.getString("sha256"))
        }
        val exclusions = ArabicWordExclusionPolicyProvider.current()
        words.filterNot { SharedSuggestionPolicy.containsBlockedWord(it) || exclusions.containsBlockedWord(it) }
    }.getOrDefault(emptyList())
}
