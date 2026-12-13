package com.yaman.keyboard.ime

import android.content.Context
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/** Uthmani remains the search source; verse insertion follows the selected orthography. */
data class QuranSurah(
    val number: Int,
    val name: String,
    val verseCount: Int,
    val displayName: String = name,
)

data class QuranVerse(
    val surahNumber: Int,
    val surahName: String,
    val ayahNumber: Int,
    val text: String,
    val displayText: String = text,
    val displaySurahName: String = surahName,
) {
    val referenceKey: String get() = "$surahNumber:$ayahNumber"
    val insertionText: String get() = insertionTextFor(QuranTextStyles.UTHMANI)
    fun insertionTextFor(quranTextStyle: String?): String {
        val isSimple = QuranTextStyles.isSimple(quranTextStyle)
        val selectedText = if (isSimple) displayText else text
        val selectedSurahName = if (isSimple) displaySurahName else surahName
        val normalizedText = QuranTextNormalization.normalizeDivineNameForInsertion(selectedText)
        return "{ $normalizedText } 【$selectedSurahName/الآية«$ayahNumber»】"
    }
    val searchableText: String by lazy(LazyThreadSafetyMode.NONE) { QuranSearch.normalizeArabic(text) }
    val searchableSurahName: String by lazy(LazyThreadSafetyMode.NONE) { QuranSearch.normalizeArabic(surahName) }
}

class QuranCatalog private constructor(
    val surahs: List<QuranSurah>,
    val verses: List<QuranVerse>,
) {
    private val byReference = verses.associateBy { it.referenceKey }

    fun verse(referenceKey: String): QuranVerse? = byReference[referenceKey]

    companion object {
        @Volatile private var cached: QuranCatalog? = null

        fun load(context: Context): QuranCatalog {
            cached?.let { return it }
            return synchronized(this) {
                cached ?: parse(context).also { cached = it }
            }
        }

        private fun parse(context: Context): QuranCatalog {
            val simpleDisplayText = parseSimpleDisplayText(context)
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            val surahs = mutableListOf<QuranSurah>()
            val verses = mutableListOf<QuranVerse>()
            var currentSurahNumber = 0
            var currentSurahName = ""
            var currentDisplaySurahName = ""
            context.assets.open("tanzil_quran_uthmani.xml").use { input ->
                parser.setInput(input, "UTF-8")
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "sura" -> {
                                currentSurahNumber = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                                currentSurahName = parser.getAttributeValue(null, "name").orEmpty()
                                if (currentSurahNumber > 0 && currentSurahName.isNotBlank()) {
                                    currentDisplaySurahName = simpleDisplayText.surahNames[currentSurahNumber]
                                        ?: error("Missing Simple Tanzil surah $currentSurahNumber")
                                    surahs += QuranSurah(currentSurahNumber, currentSurahName, 0, currentDisplaySurahName)
                                }
                            }
                            "aya" -> {
                                val ayahNumber = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                                val text = QuranTextNormalization.normalizeDivineName(
                                    parser.getAttributeValue(null, "text").orEmpty(),
                                )
                                if (currentSurahNumber > 0 && ayahNumber > 0 && text.isNotBlank()) {
                                    val referenceKey = "$currentSurahNumber:$ayahNumber"
                                    val displayText = simpleDisplayText.verses[referenceKey]
                                        ?: error("Missing Simple Tanzil verse $referenceKey")
                                    verses += QuranVerse(
                                        currentSurahNumber,
                                        currentSurahName,
                                        ayahNumber,
                                        text,
                                        QuranTextNormalization.normalizeDivineName(displayText),
                                        currentDisplaySurahName,
                                    )
                                }
                            }
                        }
                    }
                    parser.next()
                }
            }
            val counts = verses.groupingBy { it.surahNumber }.eachCount()
            val completedSurahs = surahs.map { it.copy(verseCount = counts[it.number] ?: 0) }
            require(completedSurahs.size == 114 && verses.size == 6236) { "Unexpected Tanzil Quran asset" }
            require(verses.mapTo(mutableSetOf()) { it.referenceKey } == simpleDisplayText.verses.keys) {
                "Tanzil Uthmani and Simple verse references do not match"
            }
            return QuranCatalog(completedSurahs, verses)
        }

        private data class SimpleDisplayText(
            val surahNames: Map<Int, String>,
            val verses: Map<String, String>,
        )

        private fun parseSimpleDisplayText(context: Context): SimpleDisplayText {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            val surahNames = mutableMapOf<Int, String>()
            val verses = mutableMapOf<String, String>()
            val maddOverlay = QuranSimpleMaddOverlay.load(context)
            var currentSurahNumber = 0
            context.assets.open("tanzil_quran_simple.xml").use { input ->
                parser.setInput(input, "UTF-8")
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "sura" -> {
                                currentSurahNumber = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                                val name = parser.getAttributeValue(null, "name").orEmpty()
                                if (currentSurahNumber > 0 && name.isNotBlank()) {
                                    require(surahNames.put(currentSurahNumber, name) == null) {
                                        "Duplicate Simple Tanzil surah $currentSurahNumber"
                                    }
                                }
                            }
                            "aya" -> {
                                val ayahNumber = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                                val text = parser.getAttributeValue(null, "text").orEmpty()
                                if (currentSurahNumber > 0 && ayahNumber > 0 && text.isNotBlank()) {
                                    val referenceKey = "$currentSurahNumber:$ayahNumber"
                                    val displayText = QuranSimpleMaddOverlay.apply(text, maddOverlay[referenceKey])
                                    require(verses.put(referenceKey, displayText) == null) {
                                        "Duplicate Simple Tanzil verse $referenceKey"
                                    }
                                }
                            }
                        }
                    }
                    parser.next()
                }
            }
            require(surahNames.size == 114 && verses.size == 6236) { "Unexpected Tanzil Simple Quran asset" }
            require(verses.keys.containsAll(maddOverlay.keys)) {
                "Madd overlay refers to a missing Simple Tanzil verse"
            }
            return SimpleDisplayText(surahNames, verses)
        }

    }
}

object QuranSearch {
    const val HISTORY_LIMIT = 20
    const val RESULT_LIMIT = 100

    private val referencePattern = Regex("^\\s*([0-9٠-٩۰-۹]{1,3})\\s*[:：/]\\s*([0-9٠-٩۰-۹]{1,3})\\s*$")
    private val trailingVerseNumberPattern = Regex("^(.+?)\\s+([0-9٠-٩۰-۹]{1,3})$")

    fun normalizeArabic(value: String): String = buildString(value.length) {
        value.lowercase(Locale.ROOT).forEach { char ->
            if (char == '\u0640') return@forEach // tatweel
            when (Character.getType(char)) {
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt() -> return@forEach
            }
            append(
                when (char) {
                    'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                    'ى' -> 'ي'
                    else -> char
                },
            )
        }
    }.trim().replace(Regex("\\s+"), " ")

    fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { char ->
            val western = when (char) {
                in '٠'..'٩' -> '0' + (char - '٠')
                in '۰'..'۹' -> '0' + (char - '۰')
                else -> char
            }
            append(western)
        }
    }

    fun filter(
        verses: List<QuranVerse>,
        query: String,
        selectedSurah: Int,
        history: List<String> = emptyList(),
        historyMode: Boolean = false,
        resultLimit: Int = RESULT_LIMIT,
    ): List<QuranVerse> {
        val normalizedQuery = normalizeArabic(query)
        val byReference = verses.associateBy { it.referenceKey }
        if (normalizedQuery.isBlank()) {
            val source = if (historyMode) {
                history.mapNotNull(byReference::get)
            } else {
                verses.filter { it.surahNumber == selectedSurah }
            }
            return source.take(resultLimit)
        }

        val matches = matchingVerses(verses, query, normalizedQuery)
        val matchingRecent = history.mapNotNull(byReference::get)
            .filter { verse -> matches.any { it.referenceKey == verse.referenceKey } }
        val recentReferences = matchingRecent.mapTo(mutableSetOf()) { it.referenceKey }
        return (matchingRecent + matches.filterNot { it.referenceKey in recentReferences })
            .take(resultLimit)
    }

    private fun matchingVerses(verses: List<QuranVerse>, query: String, normalizedQuery: String): List<QuranVerse> {
        val numericReference = referencePattern.matchEntire(normalizeDigits(query))
        if (numericReference != null) {
            val key = "${numericReference.groupValues[1].toInt()}:${numericReference.groupValues[2].toInt()}"
            return verses.filter { it.referenceKey == key }
        }

        val surahAndNumber = trailingVerseNumberPattern.matchEntire(normalizeDigits(normalizedQuery))
        if (surahAndNumber != null) {
            val surahQuery = normalizeArabic(surahAndNumber.groupValues[1])
            val ayahNumber = surahAndNumber.groupValues[2].toIntOrNull()
            if (ayahNumber != null) {
                val namedMatches = verses.filter {
                    it.ayahNumber == ayahNumber && it.searchableSurahName.contains(surahQuery)
                }
                if (namedMatches.isNotEmpty()) return namedMatches
            }
        }

        return verses.filter { verse ->
            verse.searchableText.contains(normalizedQuery) || verse.searchableSurahName.contains(normalizedQuery)
        }
    }

    fun addToHistory(history: List<String>, referenceKey: String): List<String> {
        val validKey = Regex("^[1-9][0-9]{0,2}:[1-9][0-9]{0,2}$")
        if (!validKey.matches(referenceKey)) return history.distinct().take(HISTORY_LIMIT)
        return (listOf(referenceKey) + history.filterNot { it == referenceKey }).distinct().take(HISTORY_LIMIT)
    }
}
