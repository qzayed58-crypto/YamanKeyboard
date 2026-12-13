package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranSearchTest {
    private val sample = listOf(
        QuranVerse(1, "الفَاتِحَة", 1, "بِسْمِ ٱللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"),
        QuranVerse(1, "الفَاتِحَة", 2, "الْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ"),
        QuranVerse(2, "الْبَقَرَة", 255, "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ"),
    )

    @Test fun arabicSearchIgnoresDiacriticsAndNormalizesAlef() {
        val found = QuranSearch.filter(sample, "الرحمن الرحيم", selectedSurah = 1)
        assertEquals(listOf("1:1"), found.map { it.referenceKey })
    }

    @Test fun blankSearchShowsOnlyTheSelectedSurah() {
        val found = QuranSearch.filter(sample, "", selectedSurah = 2)
        assertEquals(listOf("2:255"), found.map { it.referenceKey })
    }

    @Test fun numericReferenceSearchAcceptsArabicAndPersianDigits() {
        assertEquals(listOf("2:255"), QuranSearch.filter(sample, "٢:٢٥٥", selectedSurah = 1).map { it.referenceKey })
        assertEquals(listOf("2:255"), QuranSearch.filter(sample, "۲:۲۵۵", selectedSurah = 1).map { it.referenceKey })
    }

    @Test fun surahNameAndAyahNumberCanBeSearchedTogether() {
        val found = QuranSearch.filter(sample, "البقرة ٢٥٥", selectedSurah = 1)
        assertEquals(listOf("2:255"), found.map { it.referenceKey })
    }

    @Test fun historyShowsRecentReferencesInTheProvidedOrder() {
        val found = QuranSearch.filter(sample, "", selectedSurah = 1, history = listOf("2:255", "1:1"), historyMode = true)
        assertEquals(listOf("2:255", "1:1"), found.map { it.referenceKey })
    }

    @Test fun searchingWhileRecentIsSelectedStillSearchesTheWholeQuran() {
        val found = QuranSearch.filter(
            sample,
            "القيوم",
            selectedSurah = 1,
            history = listOf("1:2"),
            historyMode = true,
        )
        assertEquals(listOf("2:255"), found.map { it.referenceKey })
    }

    @Test fun matchingRecentVersesAreSuggestionsBeforeOtherSearchResults() {
        val found = QuranSearch.filter(
            sample,
            "الله",
            selectedSurah = 1,
            history = listOf("1:2", "2:255", "1:1"),
            historyMode = true,
        )
        assertEquals(listOf("2:255", "1:1"), found.map { it.referenceKey })
    }

    @Test fun selectedVerseUsesTheExactInsertionFormat() {
        val verse = QuranVerse(1, "الفاتحة", 1, "الحمد لله رب العالمين")
        assertEquals("{ الحمد لله رب العالمين } 【الفاتحة/الآية«1»】", verse.insertionText)
    }

    @Test fun insertionKeepsOnlyTheHaaVowelForAllahAndAttachedWawAllah() {
        val examples = listOf(
            "ٱللَّٰهُ" to "اللهُ",
            "ٱللَّٰهَ" to "اللهَ",
            "ٱللَّٰهِ" to "اللهِ",
            "وَٱللَّٰهُ" to "واللهُ",
            "وَٱللَّٰهَ" to "واللهَ",
            "وَٱللَّٰهِ" to "واللهِ",
        )

        examples.forEach { (input, expected) ->
            val verse = QuranVerse(1, "الفاتحة", 1, input, input, "الفاتحة")
            listOf(QuranTextStyles.UTHMANI, QuranTextStyles.SIMPLE).forEach { style ->
                val insertedBody = verse.insertionTextFor(style)
                    .substringAfter("{ ").substringBefore(" }")
                assertEquals(expected, insertedBody)
            }
        }
    }

    @Test fun insertionDropsShaddaOnHaaButKeepsItsVowel() {
        val input = "\u0671\u0644\u0644\u0651\u064E\u0670\u0647\u0651\u064F"
        val verse = QuranVerse(1, "الفاتحة", 1, input)
        val insertedBody = verse.insertionText.substringAfter("{ ").substringBefore(" }")

        assertEquals("اللهُ", insertedBody)
    }

    @Test fun insertionLeavesNonDivineNameWordsUntouched() {
        val text = "يُضْلِلْهُ وَٱللَّهْوِ"
        val verse = QuranVerse(1, "الفاتحة", 1, text)
        val insertedBody = verse.insertionText.substringAfter("{ ").substringBefore(" }")

        assertEquals(text, insertedBody)
    }

    @Test fun insertionUsesSelectedOrthographyWhileSearchRemainsUthmani() {
        val uthmaniText = "ٱلسَّمَٰوَٰتِ"
        val simpleText = "السَّمَاوَاتِ"
        val verse = QuranVerse(2, "ٱلْبَقَرَة", 29, uthmaniText, simpleText, "البقرة")

        assertEquals(simpleText, verse.displayText)
        assertEquals(uthmaniText, verse.text)
        assertEquals("{ $uthmaniText } 【ٱلْبَقَرَة/الآية«29»】", verse.insertionTextFor(QuranTextStyles.UTHMANI))
        assertEquals("{ $simpleText } 【البقرة/الآية«29»】", verse.insertionTextFor(QuranTextStyles.SIMPLE))
        assertEquals(QuranSearch.normalizeArabic(uthmaniText), verse.searchableText)
    }

    @Test fun displayedMaddTextIsExactlyTheTextInsertedForEachOrthography() {
        val uthmaniText = "ٱلٓمٓ"
        val simpleText = QuranSimpleMaddOverlay.apply("الم", "2=0653;3=0653")
        val verse = QuranVerse(2, "ٱلْبَقَرَة", 1, uthmaniText, simpleText, "البقرة")
        val uthmaniInsertedBody = verse.insertionTextFor(QuranTextStyles.UTHMANI)
            .substringAfter("{ ").substringBefore(" }")
        val simpleInsertedBody = verse.insertionTextFor(QuranTextStyles.SIMPLE)
            .substringAfter("{ ").substringBefore(" }")

        assertEquals(uthmaniText, uthmaniInsertedBody)
        assertEquals(simpleText, verse.displayText)
        assertEquals(verse.displayText, simpleInsertedBody)
        assertEquals("الٓمٓ", simpleInsertedBody)
    }

    @Test fun divineNameIsTheSameInBothInsertionStylesWithoutDaggerAlif() {
        val verse = QuranVerse(
            2,
            "ٱلْبَقَرَة",
            159,
            "ٱللَّٰهُ ٱلرَّحْمَٰنُ",
            "اللَّٰهُ الرَّحْمَانُ",
            "البقرة",
        )

        assertEquals(
            "{ اللهُ ٱلرَّحْمَٰنُ } 【ٱلْبَقَرَة/الآية«159»】",
            verse.insertionTextFor(QuranTextStyles.UTHMANI),
        )
        assertEquals(
            "{ اللهُ الرَّحْمَانُ } 【البقرة/الآية«159»】",
            verse.insertionTextFor(QuranTextStyles.SIMPLE),
        )
    }

    @Test fun historyMovesDuplicatesToFrontAndKeepsOnlyTwenty() {
        val old = (1..20).map { "$it:1" }
        val moved = QuranSearch.addToHistory(old, "3:9")
        assertEquals(20, moved.size)
        assertEquals("3:9", moved.first())
        assertTrue("20:1" !in moved)
        assertEquals(moved, QuranSearch.addToHistory(moved, "3:9"))
    }
}
