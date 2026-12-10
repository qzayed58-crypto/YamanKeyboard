package com.yaman.keyboard.ime

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.IOException

/** Offline reader and verifier for the Chinese assets bundled in the APK. */
internal object ChineseLanguagePackManager {
    private const val MAX_PINYIN_FILE_BYTES = 6_000_000
    private val WORD_FILE_NAMES = setOf(ChineseLanguagePackPolicy.WORDS_FILE, ChineseLanguagePackPolicy.PINYIN_FILE)

    internal fun verifyPinyinFile(
        bytes: ByteArray,
        spec: LanguagePackManifestFile,
        requireUniqueEntries: Boolean = true,
        includeWord: (String) -> Boolean = { true },
    ): List<ChinesePinyinRecord> {
        if (bytes.isEmpty() || bytes.size > MAX_PINYIN_FILE_BYTES) throw IOException("Invalid Chinese Pinyin-file size")
        if (spec.bytes != null && bytes.size.toLong() != spec.bytes) throw IOException("Chinese Pinyin-file size mismatch")
        if (ChineseLanguagePackPolicy.sha256(bytes) != spec.sha256) throw IOException("Chinese Pinyin-file checksum mismatch")
        if (bytes.last() != '\n'.code.toByte()) throw IOException("Chinese Pinyin file is missing its final line ending")
        val pattern = Regex("[a-zv]+[1-5](?: [a-zv]+[1-5])*")
        val seen = if (requireUniqueEntries) hashSetOf<String>() else null
        val records = mutableListOf<ChinesePinyinRecord>()
        val count = ByteArrayInputStream(bytes).bufferedReader(Charsets.UTF_8).useLines { lines ->
            var n = 0
            lines.forEach { line ->
                if (seen != null && !seen.add(line)) throw IOException("Chinese Pinyin file contains duplicate entries")
                val tab = line.indexOf('\t')
                if (tab <= 0 || line.indexOf('\t', tab + 1) >= 0) throw IOException("Chinese Pinyin file contains an invalid entry")
                val word = line.substring(0, tab); val pinyin = line.substring(tab + 1)
                if (!isLearnableSuggestionWord(word, Lang.ZH) || !pattern.matches(pinyin) ||
                    word.codePointCount(0, word.length) != pinyin.count { it == ' ' } + 1
                ) throw IOException("Chinese Pinyin file contains an invalid entry")
                if (includeWord(word)) records += ChinesePinyinRecord(word, pinyin)
                n++
            }
            n
        }
        if (count != spec.entries) throw IOException("Chinese Pinyin entry count mismatch")
        return records
    }

    fun readBundledPinyin(context: Context): List<ChinesePinyinRecord> = runCatching {
        fun asset(name: String) = context.assets.open("${ChineseLanguagePackPolicy.ASSET_DIRECTORY}/$name").use { it.readBytes() }
        val bytes = asset(ChineseLanguagePackPolicy.MANIFEST_FILE)
        val manifest = LanguagePackManifestPolicy.parse(bytes, ChineseLanguagePackPolicy.LANGUAGE_NAME, listOf(WORD_FILE_NAMES))
        LanguagePackManifestPolicy.verifyWordFileContents(asset(ChineseLanguagePackPolicy.WORDS_FILE), manifest.files.getValue(ChineseLanguagePackPolicy.WORDS_FILE), Lang.ZH)
        val exclusions = ArabicWordExclusionPolicyProvider.current()
        val records = verifyPinyinFile(asset(ChineseLanguagePackPolicy.PINYIN_FILE), manifest.files.getValue(ChineseLanguagePackPolicy.PINYIN_FILE)) {
            !SharedSuggestionPolicy.containsBlockedWord(it) && !exclusions.containsBlockedWord(it)
        }
        records
    }.getOrDefault(emptyList())
}
