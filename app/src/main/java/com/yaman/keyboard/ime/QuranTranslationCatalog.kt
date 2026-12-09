package com.yaman.keyboard.ime

import android.content.Context

/** Metadata for one unchanged QuranEnc CSV corpus bundled for the non-commercial app. */
data class QuranTranslationInfo(
    val language: Lang,
    val translationKey: String,
    val fileName: String,
    val version: String,
    val csvVersion: String,
    val attribution: String,
) {
    val sourceUrl: String get() = "https://quranenc.com/en/browse/$translationKey"
}

data class QuranTranslationVerse(
    val translation: String,
    val footnotes: String,
)

object QuranTranslationCatalog {
    private val entries = listOf(
        QuranTranslationInfo(
            Lang.EN,
            "english_saheeh",
            "english_saheeh_v1.1.2-csv.1.csv",
            "1.1.2",
            "v1.1.2-csv.1",
            "Saheeh International — issued by Noor International Center · QuranEnc.com · v1.1.2-csv.1",
        ),
        QuranTranslationInfo(
            Lang.TR,
            "turkish_shahin",
            "turkish_shahin_v1.0.0-csv.1.csv",
            "1.0.0",
            "v1.0.0-csv.1",
            "Dr. Ali Özek ve diğerleri · QuranEnc.com · sürüm v1.0.0-csv.1",
        ),
        QuranTranslationInfo(
            Lang.ID,
            "indonesian_affairs",
            "indonesian_affairs_v1.0.1-csv.1.csv",
            "1.0.1",
            "v1.0.1-csv.1",
            "Terjemahan Kementerian Agama · QuranEnc.com · versi v1.0.1-csv.1",
        ),
        QuranTranslationInfo(
            Lang.ZH,
            "chinese_makin",
            "chinese_makin_v1.0.2-csv.1.csv",
            "1.0.2",
            "v1.0.2-csv.1",
            "马坚译本 · 来源：QuranEnc.com · 版本 v1.0.2-csv.1",
        ),
        QuranTranslationInfo(
            Lang.JA,
            "japanese_saeedsato",
            "japanese_saeedsato_v1.0.13-csv.1.csv",
            "1.0.13",
            "v1.0.13-csv.1",
            "翻訳：Saeed Sato · Rowwad Translation Center · QuranEnc.com · 版本 v1.0.13-csv.1",
        ),
        QuranTranslationInfo(
            Lang.FR,
            "french_rashid",
            "french_rashid_v1.0.3-csv.1.csv",
            "1.0.3",
            "v1.0.3-csv.1",
            "Traduction : Rachid Maach · QuranEnc.com · version v1.0.3-csv.1",
        ),
        QuranTranslationInfo(
            Lang.ES,
            "spanish_garcia",
            "spanish_garcia_v1.0.2-csv.1.csv",
            "1.0.2",
            "v1.0.2-csv.1",
            "Traducción: Isa García · QuranEnc.com · versión v1.0.2-csv.1",
        ),
    )
    private val byLanguage = entries.associateBy { it.language }

    val supportedLanguages: Set<Lang> get() = byLanguage.keys

    fun infoFor(language: Lang): QuranTranslationInfo? = byLanguage[language]

    fun shouldShowAttributionAboveFatiha(
        language: Lang,
        selectedSurah: Int,
        searchFocused: Boolean,
        searchQuery: String,
        historyMode: Boolean,
    ): Boolean = infoFor(language) != null && selectedSurah == 1 &&
        !searchFocused && searchQuery.isBlank() && !historyMode

    /** Reads the original CSV asset without rewriting its translation or footnote fields. */
    fun load(context: Context, info: QuranTranslationInfo): Map<String, QuranTranslationVerse> {
        val csv = context.assets.open("quran_translations/${info.fileName}")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return QuranTranslationCsvParser.parse(
            csv = csv,
            expectedTranslationKey = info.translationKey,
            expectedCsvVersion = info.csvVersion,
        )
    }
}

/** Minimal RFC 4180 parser: decoded field values are returned verbatim, with no trimming or rewriting. */
internal object QuranTranslationCsvParser {
    private val expectedColumns = listOf("id", "sura", "aya", "translation", "footnotes")

    fun parse(
        csv: String,
        expectedTranslationKey: String,
        expectedCsvVersion: String,
        expectedVerseCount: Int = 6_236,
    ): Map<String, QuranTranslationVerse> {
        val rows = parseRows(csv)
        require(rows.size == expectedVerseCount + 2) { "Unexpected QuranEnc CSV row count: ${rows.size}" }
        val metadata = rows[0].firstOrNull().orEmpty().removePrefix("\uFEFF")
        require(metadata.contains("Translation ID: $expectedTranslationKey")) {
            "Unexpected QuranEnc translation ID"
        }
        require(metadata.contains(expectedCsvVersion)) { "Unexpected QuranEnc CSV version" }
        require(rows[1] == expectedColumns) { "Unexpected QuranEnc CSV columns" }

        val verses = LinkedHashMap<String, QuranTranslationVerse>(expectedVerseCount)
        rows.drop(2).forEach { row ->
            require(row.size == expectedColumns.size) { "Malformed QuranEnc verse row" }
            val surah = row[1].toIntOrNull() ?: error("Invalid QuranEnc surah number")
            val ayah = row[2].toIntOrNull() ?: error("Invalid QuranEnc ayah number")
            require(surah in 1..114 && ayah > 0) { "Invalid QuranEnc verse reference" }
            val key = "$surah:$ayah"
            require(
                verses.put(key, QuranTranslationVerse(translation = row[3], footnotes = row[4])) == null,
            ) { "Duplicate QuranEnc verse $key" }
        }
        require(verses.size == expectedVerseCount) { "Unexpected QuranEnc verse count: ${verses.size}" }
        return verses
    }

    private fun parseRows(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var index = 0

        while (index < csv.length) {
            val char = csv[index]
            if (inQuotes) {
                when {
                    char == '"' && index + 1 < csv.length && csv[index + 1] == '"' -> {
                        field.append('"')
                        index += 2
                    }
                    char == '"' -> {
                        inQuotes = false
                        index++
                    }
                    else -> {
                        field.append(char)
                        index++
                    }
                }
                continue
            }

            when (char) {
                '"' -> {
                    require(field.isEmpty()) { "Unexpected quote in QuranEnc CSV field" }
                    inQuotes = true
                    index++
                }
                ',' -> {
                    fields += field.toString()
                    field.setLength(0)
                    index++
                }
                '\r', '\n' -> {
                    fields += field.toString()
                    field.setLength(0)
                    rows += fields
                    fields = mutableListOf()
                    if (char == '\r' && index + 1 < csv.length && csv[index + 1] == '\n') index += 2
                    else index++
                }
                else -> {
                    field.append(char)
                    index++
                }
            }
        }
        require(!inQuotes) { "Unclosed quoted field in QuranEnc CSV" }
        if (field.isNotEmpty() || fields.isNotEmpty()) {
            fields += field.toString()
            rows += fields
        }
        return rows
    }
}
