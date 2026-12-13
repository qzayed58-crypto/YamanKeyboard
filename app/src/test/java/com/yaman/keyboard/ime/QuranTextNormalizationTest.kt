package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class QuranTextNormalizationTest {
    @Test fun rewritesTheNameWithPlainAlefAndLamShaddaFatha() {
        val input = "\u0671\u0644\u0644\u0651\u064E\u0647\u064F"
        val expected = "\u0627\u0644\u0644\u0651\u064E\u0647\u064F"

        assertEquals(expected, QuranTextNormalization.normalizeDivineName(input))
    }

    @Test fun addsLamFathaWhenMissingAndPreservesTheHaaVowel() {
        val input = "\u0671\u0644\u0644\u0651\u0647\u0650"
        val expected = "\u0627\u0644\u0644\u0651\u064E\u0647\u0650"

        assertEquals(expected, QuranTextNormalization.normalizeDivineName(input))
    }

    @Test fun removesDaggerAlifFromDivineNameAndInsertsTheNormalizedText() {
        val input = "\u0671\u0644\u0644\u0651\u064E\u0670\u0647\u0650"
        val expected = "\u0627\u0644\u0644\u0651\u064E\u0647\u0650"
        val normalized = QuranTextNormalization.normalizeDivineName(input)
        val verse = QuranVerse(2, "البقرة", 159, normalized)

        assertEquals(expected, normalized)
        assertEquals("{ $expected } 【البقرة/الآية«159»】", verse.insertionText)
    }

    @Test fun addsMaddWithinWordsAndAcrossWordBoundariesWithoutChangingOtherText() {
        val input = "قَالُوا فِي"
        val expected = "قَالُوٓا فِيٓ"

        assertEquals(expected, QuranTextNormalization.addMaddMarks(input, listOf(3, 6)))
    }

    @Test fun addsMaddToTheMarkedLettersAtTheStartOfSurahsAndDoesNotDuplicateIt() {
        val unmarked = "الم"
        val marked = "الٓمٓ"

        assertEquals(marked, QuranTextNormalization.addMaddMarks(unmarked, listOf(1, 2)))
        assertEquals(marked, QuranTextNormalization.addMaddMarks(marked, listOf(1, 2)))
    }

    @Test fun leavesAllahummaExactlyAsItAppearsInTheSource() {
        val allahumma = "\u0671\u0644\u0644\u0651\u064E\u0647\u064F\u0645\u0651\u064E"

        assertEquals(allahumma, QuranTextNormalization.normalizeDivineName(allahumma))
    }

    @Test fun preservesRequestedAllahAndAllahummaInSimpleOrthography() {
        val text = "اللَّهُ اللهم"

        assertEquals(text, QuranTextNormalization.normalizeDivineName(text))
    }

    @Test fun preservesEachQuranicHaaVowelAndRemovesOnlyHaaShadda() {
        val input = listOf('\u064F', '\u064E', '\u0650').joinToString(" ") { vowel ->
            "\u0671\u0644\u0644\u0651\u064E\u0647${vowel}\u0651"
        }
        val expected = listOf('\u064F', '\u064E', '\u0650').joinToString(" ") { vowel ->
            "\u0627\u0644\u0644\u0651\u064E\u0647${vowel}"
        }

        assertEquals(expected, QuranTextNormalization.normalizeDivineName(input))
    }

    @Test fun normalizesNamesWithPrefixesButKeepsContractedLillahSpelling() {
        val input = "\u0628\u0650\u0671\u0644\u0644\u0651\u064E\u0647\u0650 " +
            "\u0644\u0650\u0644\u0651\u064E\u0647\u0650"
        val expected = "\u0628\u0650\u0627\u0644\u0644\u0651\u064E\u0647\u0650 " +
            "\u0644\u0650\u0644\u0651\u064E\u0647\u0650"

        assertEquals(expected, QuranTextNormalization.normalizeDivineName(input))
    }

    @Test fun doesNotRewriteAllahLikePartsInOtherWords() {
        val unrelatedWords = "\u064A\u064F\u0636\u0652\u0644\u0650\u0644\u0652\u0647\u064F " +
            "\u0648\u064E\u0671\u0644\u0644\u0651\u064E\u0670\u0647\u0652\u0648\u0650"

        assertEquals(unrelatedWords, QuranTextNormalization.normalizeDivineName(unrelatedWords))
    }
}
