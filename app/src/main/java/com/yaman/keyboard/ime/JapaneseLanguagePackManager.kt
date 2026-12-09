package com.yaman.keyboard.ime

import android.content.Context
import java.io.IOException

/** Offline readers and validators for Japanese assets bundled in the APK. */
internal object JapaneseLanguagePackManager {
    internal fun verifyReadingFile(bytes: ByteArray, spec: LanguagePackManifestFile): List<JapaneseReadingRecord> {
        if (bytes.isEmpty() || bytes.size > JapaneseLanguagePackPolicy.MAX_READINGS_FILE_BYTES) throw IOException("Invalid Japanese reading-file size")
        if (spec.bytes != null && bytes.size.toLong() != spec.bytes) throw IOException("Japanese reading-file size mismatch")
        if (LanguagePackManifestPolicy.sha256(bytes) != spec.sha256) throw IOException("Japanese reading-file checksum mismatch")
        val text = bytes.toString(Charsets.UTF_8)
        if (!text.endsWith("\n")) throw IOException("Japanese reading file is missing its final line ending")
        val lines = text.dropLast(1).split('\n')
        if (lines.size != spec.entries || lines.toSet().size != lines.size) throw IOException("Japanese reading-file entry count or uniqueness check failed")
        return lines.map { line ->
            val fields = line.split('\t', limit = 2)
            if (fields.size != 2 || fields[0] != JapaneseScriptPolicy.normalizeReading(fields[0]) ||
                !JapaneseScriptPolicy.isHiraganaReading(fields[0]) || !JapaneseScriptPolicy.containsKanji(fields[1]) ||
                !isLearnableSuggestionWord(fields[1], Lang.JA))
                throw IOException("Japanese reading file contains an invalid entry")
            JapaneseReadingRecord(fields[0], fields[1])
        }
    }

    fun readBundledReadings(context: Context): List<JapaneseReadingRecord> = runCatching {
        fun asset(name: String) = context.assets.open("${JapaneseLanguagePackPolicy.ASSET_DIRECTORY}/$name").use { it.readBytes() }
        val manifestBytes = asset(JapaneseLanguagePackPolicy.MANIFEST_FILE)
        val manifest = LanguagePackManifestPolicy.parse(manifestBytes, JapaneseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(
                setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE),
                setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE, JapaneseLanguagePackPolicy.INDEX_ARCHIVE_FILE),
            ))
        val words = LanguagePackManifestPolicy.verifyWordFile(asset(JapaneseLanguagePackPolicy.WORD_FILE), manifest.files.getValue(JapaneseLanguagePackPolicy.WORD_FILE), Lang.JA)
        require(words.isNotEmpty())
        val readings = verifyReadingFile(asset(JapaneseLanguagePackPolicy.READINGS_FILE), manifest.files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE))
        val exclusions = ArabicWordExclusionPolicyProvider.current()
        readings.filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) || exclusions.containsBlockedWord(it.word) || exclusions.containsBlockedWord(it.reading) }
    }.getOrDefault(emptyList())
}
