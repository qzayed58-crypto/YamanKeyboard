package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TranslationSuggestionReplacementTest {
    @Test fun replacesOneTypedLetterAndAddsOneSpaceWithoutPunctuation() {
        val plan = translationSuggestionReplacementPlan(
            draft = "ع",
            selectionStart = 1,
            selectionEnd = 1,
            suggestion = "على",
        )

        assertEquals("على ", plan.text)
        assertEquals(plan.text.length, plan.cursorPosition)
        assertFalse(plan.text.contains('،') || plan.text.contains(','))
    }

    @Test fun replacesEveryLetterOfTheTypedPrefixAndKeepsEarlierWords() {
        val draft = "مرحبا عل"
        val plan = translationSuggestionReplacementPlan(
            draft = draft,
            selectionStart = draft.length,
            selectionEnd = draft.length,
            suggestion = "على",
        )

        assertEquals("مرحبا على ", plan.text)
        assertEquals(plan.text.length, plan.cursorPosition)
    }

    @Test fun reusesTheExistingSpaceAfterThePrefixAndKeepsTheFollowingWord() {
        val draft = "مرحبا عل rest"
        val cursor = "مرحبا عل".length
        val plan = translationSuggestionReplacementPlan(
            draft = draft,
            selectionStart = cursor,
            selectionEnd = cursor,
            suggestion = "على",
        )

        assertEquals("مرحبا على rest", plan.text)
        assertEquals("مرحبا على ".length, plan.cursorPosition)
    }
}
