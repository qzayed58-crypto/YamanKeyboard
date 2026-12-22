package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionTextSizeTest {
    @Test fun bottomThreeShareTheTopFourBaseSize() {
        // الثلاثة التي في الأسفل بنفس حجم الأربعة التي في الأعلى تماماً:
        // أساس واحد للصفين، عربياً ولاتينياً، والكلمة القصيرة تظهر به
        // في الصفين سواء.
        assertEquals(14f, suggestionBaseSize(arabic = true), 0.01f)
        assertEquals(16f, suggestionBaseSize(arabic = false), 0.01f)
        assertEquals(
            suggestionTextSize(suggestionBaseSize(arabic = true), "كتاب", slots = 4),
            suggestionTextSize(suggestionBaseSize(arabic = true), "كتاب", slots = 3),
            0.01f,
        )
        assertEquals(
            suggestionTextSize(suggestionBaseSize(arabic = false), "book", slots = 4),
            suggestionTextSize(suggestionBaseSize(arabic = false), "book", slots = 3),
            0.01f,
        )
    }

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
