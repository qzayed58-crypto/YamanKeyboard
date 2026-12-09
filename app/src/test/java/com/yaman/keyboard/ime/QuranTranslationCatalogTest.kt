package com.yaman.keyboard.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranTranslationCatalogTest {
    @Test fun everyKeyboardLanguageSelectsOnlyItsMatchingPublishedTranslation() {
        val expectedKeys = mapOf(
            Lang.EN to "english_saheeh",
            Lang.TR to "turkish_shahin",
            Lang.ID to "indonesian_affairs",
            Lang.ZH to "chinese_makin",
            Lang.JA to "japanese_saeedsato",
            Lang.FR to "french_rashid",
            Lang.ES to "spanish_garcia",
        )

        for (language in Lang.values()) {
            assertEquals(
                "Unexpected Quran translation for ${language.id}",
                expectedKeys[language],
                QuranTranslationCatalog.infoFor(language)?.translationKey,
            )
        }
        assertEquals(
            setOf(Lang.EN, Lang.TR, Lang.ID, Lang.ZH, Lang.JA, Lang.FR, Lang.ES),
            QuranTranslationCatalog.supportedLanguages,
        )
    }

    @Test fun arabicAndKoreanNeverFallBackToAnotherLanguageTranslation() {
        assertNull(QuranTranslationCatalog.infoFor(Lang.AR))
        assertNull(QuranTranslationCatalog.infoFor(Lang.KO))
        assertFalse(Lang.AR in QuranTranslationCatalog.supportedLanguages)
        assertFalse(Lang.KO in QuranTranslationCatalog.supportedLanguages)
    }

    @Test fun attributionAppearsOnlyAboveFatihaOutsideSearchAndHistory() {
        for (language in QuranTranslationCatalog.supportedLanguages) {
            assertTrue(
                QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
                    language, selectedSurah = 1, searchFocused = false, searchQuery = "", historyMode = false,
                ),
            )
        }
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.EN, selectedSurah = 2, searchFocused = false, searchQuery = "", historyMode = false,
        ))
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.EN, selectedSurah = 1, searchFocused = true, searchQuery = "", historyMode = false,
        ))
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.EN, selectedSurah = 1, searchFocused = false, searchQuery = "mercy", historyMode = false,
        ))
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.EN, selectedSurah = 1, searchFocused = false, searchQuery = "", historyMode = true,
        ))
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.AR, selectedSurah = 1, searchFocused = false, searchQuery = "", historyMode = false,
        ))
        assertFalse(QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
            Lang.KO, selectedSurah = 1, searchFocused = false, searchQuery = "", historyMode = false,
        ))
    }

    @Test fun eachBundledTranslationHasItsOwnSourceVersionAndLocalizedAttribution() {
        for (language in QuranTranslationCatalog.supportedLanguages) {
            val info = QuranTranslationCatalog.infoFor(language)
                ?: error("Missing translation for ${language.id}")
            assertTrue(info.translationKey.isNotBlank())
            assertTrue(info.fileName.endsWith(".csv"))
            assertTrue(info.version.isNotBlank())
            assertTrue(info.csvVersion.startsWith("v${info.version}-csv."))
            assertTrue(info.attribution.contains("QuranEnc.com"))
            assertTrue(info.sourceUrl.contains(info.translationKey))
        }
    }

    @Test fun everyBundledCsvParsesWithAllQuranVerseReferences() {
        val workingDirectory = File(System.getProperty("user.dir") ?: ".")
        for (language in QuranTranslationCatalog.supportedLanguages) {
            val info = QuranTranslationCatalog.infoFor(language)!!
            val asset = listOf(
                File(workingDirectory, "src/main/assets/quran_translations/${info.fileName}"),
                File(workingDirectory, "app/src/main/assets/quran_translations/${info.fileName}"),
            ).firstOrNull(File::isFile) ?: error("Missing bundled translation ${info.fileName}")
            val verses = QuranTranslationCsvParser.parse(
                csv = asset.readText(Charsets.UTF_8),
                expectedTranslationKey = info.translationKey,
                expectedCsvVersion = info.csvVersion,
            )

            assertEquals(info.fileName, 6_236, verses.size)
            assertTrue(verses.getValue("1:1").translation.isNotBlank())
            assertTrue(verses.getValue("114:6").translation.isNotBlank())
        }
    }

    @Test fun csvParserPreservesTranslationAndFootnoteTextIncludingEscapesAndLineBreaks() {
        val csv = listOf(
            "Translation Info:# Translation ID: sample# v0.1-csv.1",
            "id,sura,aya,translation,footnotes",
            "1,1,1,\"He said \"\"mercy\"\", and peace.\nsecond line \",\"[1] note, exactly as supplied\"",
        ).joinToString("\r\n")

        val verses = QuranTranslationCsvParser.parse(
            csv = csv,
            expectedTranslationKey = "sample",
            expectedCsvVersion = "v0.1-csv.1",
            expectedVerseCount = 1,
        )

        assertEquals(
            QuranTranslationVerse(
                translation = "He said \"mercy\", and peace.\nsecond line ",
                footnotes = "[1] note, exactly as supplied",
            ),
            verses["1:1"],
        )
    }
}
