package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionTextSizeTest {
    @Test fun shortWordsKeepBaseSizeInArabicAndLatin() {
        assertEquals(14f, suggestionTextSize(14f, "كتاب", slots = 7), 0.01f)
        assertEquals(16f, suggestionTextSize(16f, "book", slots = 4), 0.01f)
    }

    @Test fun longArabicWordShrinksByLetterCount() {
        val size = suggestionTextSize(14f, "المسؤوليات", slots = 7)
        assertTrue(size < 14f)
        assertTrue(size >= 7.5f)
        // كلما زادت الحروف صغر الحجم أكثر.
        assertTrue(suggestionTextSize(14f, "المسؤولياتهم", slots = 7) < size)
    }

    @Test fun longLatinWordShrinksByLetterCount() {
        assertTrue(suggestionTextSize(16f, "responsibilities", slots = 4) < 16f)
    }

    @Test fun moreSlotsMeansSmallerSizeForSameWord() {
        assertTrue(
            suggestionTextSize(14f, "المسؤوليات", slots = 7) <
                suggestionTextSize(14f, "المسؤوليات", slots = 4),
        )
    }

    @Test fun diacriticsDoNotCountAsLetters() {
        assertEquals(
            suggestionTextSize(14f, "المسؤوليات", slots = 7),
            suggestionTextSize(14f, "الْمَسْؤُولِيَّات", slots = 7),
            0.01f,
        )
    }
}
