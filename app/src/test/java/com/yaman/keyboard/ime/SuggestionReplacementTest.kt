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
