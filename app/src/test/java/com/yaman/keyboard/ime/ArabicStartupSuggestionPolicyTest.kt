package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicStartupSuggestionPolicyTest {
    @Test fun emptyArabicStartupUsesFixedRightToLeftRowWithoutCallingDictionaryLookup() {
        var dictionarySearchCalls = 0
        val resolution = ArabicStartupSuggestionPolicy.resolve(
            language = Lang.AR,
            hasInputText = false,
            isNormalKeyboard = true,
        ) {
            dictionarySearchCalls++
            listOf("اقتراح من القاموس")
        }

        assertTrue(resolution.usedFixedInitialRow)
        assertEquals(listOf("لا", "إله", "إلا", "الله"), resolution.candidates)
        assertEquals(0, dictionarySearchCalls)
        // العبارة وحدها تُعرض معكوسة عن قائمتها: «لا» في اليمين
        // و«الله» في اليسار، فتُقرأ كما تُكتب.
        assertEquals(
            listOf("الله", "إلا", "إله", "لا"),
            ArabicStartupSuggestionPolicy.visibleOrder(
                candidates = resolution.candidates,
                isArabic = true,
                hasInputText = false,
                translationSuggestionsActive = false,
                sevenSuggestions = false,
                candidateCount = 4,
            ),
        )
    }

    @Test fun typedArabicTextContinuesThroughTheSearchPath() {
        var dictionarySearchCalls = 0
        val searched = listOf("مرشح١", "مرشح٢", "مرشح٣", "مرشح٤", "مرشح٥", "مرشح٦", "مرشح٧")
        val resolution = ArabicStartupSuggestionPolicy.resolve(
            language = Lang.AR,
            hasInputText = true,
            isNormalKeyboard = true,
        ) {
            dictionarySearchCalls++
            searched
        }

        assertFalse(resolution.usedFixedInitialRow)
        assertEquals(searched, resolution.candidates)
        assertEquals(1, dictionarySearchCalls)
    }
}
