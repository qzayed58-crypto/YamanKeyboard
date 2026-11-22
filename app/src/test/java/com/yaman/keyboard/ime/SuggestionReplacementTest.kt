package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionReplacementTest {
    @Test fun replacesOneTwoAndLongerTypedArabicPrefixesAndAddsOnlyASpace() {
        listOf("ع", "عل", "علي").forEach { prefix ->
            val plan = suggestionReplacementPlan(prefix, "", "على")
            assertEquals(prefix, plan.prefix)
            assertEquals(0, plan.contextBefore.length)
            assertEquals("على ", plan.textToCommit)
        }
    }

    @Test fun replacesOnlyTheCurrentSearchWordAndKeepsSurroundingText() {
        val text = "search for c tomorrow"
        val cursor = "search for c".length
        val replacement = replaceSuggestionWordInText(text, cursor, cursor, "coffee")
        assertEquals("search for coffee tomorrow", replacement.text)
        assertEquals("search for coffee".length, replacement.cursor)
    }

    @Test fun replacesTheWholeCurrentWordWhenTheCursorIsInsideIt() {
        val text = "I chose color today"
        val cursor = "I chose col".length
        val replacement = replaceSuggestionWordInText(text, cursor, cursor, "colour")
        assertEquals("I chose colour today", replacement.text)
        assertEquals("I chose colour".length, replacement.cursor)
    }

    @Test fun anExplicitSelectionChangesOnlyThatSelection() {
        val replacement = replaceSuggestionWordInText("one two three", 4, 7, "second")
        assertEquals("one second three", replacement.text)
        assertEquals("one second".length, replacement.cursor)
    }

    @Test fun replacesAWholePrefixLongerThanTheOldCursorWindow() {
        val prefix = "ع".repeat(256)
        val plan = suggestionReplacementPlan("قبل $prefix", "", "على")
        assertEquals(prefix.length, plan.prefixLength)
        assertEquals("قبل ", plan.contextBefore)
        assertEquals("على ", plan.textToCommit)
    }

    @Test fun usesAnExistingFollowingSpaceInsteadOfAddingADuplicate() {
        val plan = suggestionReplacementPlan("ع", " rest", "على")
        assertEquals("على", plan.textToCommit)
    }

    @Test fun keepsContextWhenSuggestingAtAWordBoundaryAndSeparatesTheSuggestion() {
        val plan = suggestionReplacementPlan("مرحبا ", "", "بك")
        assertEquals("", plan.prefix)
        assertEquals("مرحبا ", plan.contextBefore)
        assertEquals("بك ", plan.textToCommit)
        assertTrue(!plan.textToCommit.contains('،') && !plan.textToCommit.contains(','))
    }
}
