package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiKeyInputPolicyTest {
    @Test fun removesArabicLettersDigitsAndMarksButKeepsLatinDigitsAndPunctuation() {
        assertEquals("sk-_abc_123+=/", ApiKeyInputPolicy.withoutArabic("sk-مفتاح_١٢٣abc_123+=/"))
    }

    @Test fun handlesSupplementaryArabicCodePointsWithoutDroppingNeighboringText() {
        val supplementaryArabic = String(Character.toChars(0x1EE00))
        assertEquals("AB-9", ApiKeyInputPolicy.withoutArabic("A${supplementaryArabic}B-٩9"))
    }

    @Test fun leavesOrdinaryAsciiAndOtherScriptsUnchanged() {
        val value = "AIzaSy-test_123.😃"
        assertEquals(value, ApiKeyInputPolicy.withoutArabic(value))
    }
}
