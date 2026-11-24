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

    @Test fun clipboardInsertionRejectsArabicAndKeepsEveryOtherCharacter() {
        val source = "sk-!@#$%^&*()_+-=[]{};':,./?\\|`~€漢字-مفتاح"
        val accepted = "sk-!@#$%^&*()_+-=[]{};':,./?\\|`~€漢字-"
        val result = ApiKeyInputPolicy.replaceSelection("before-old-after", 7, 10, source)

        assertEquals("before-$accepted-after", result.text)
        assertEquals(7 + accepted.length, result.cursor)
    }

    @Test fun clipboardInsertionReplacesSelectionAndKeepsCursorAtAcceptedTextEnd() {
        val result = ApiKeyInputPolicy.replaceSelection("left-RIGHT", 5, 10, "AمB!漢")

        assertEquals("left-AB!漢", result.text)
        assertEquals("left-AB!漢".length, result.cursor)
    }
}
