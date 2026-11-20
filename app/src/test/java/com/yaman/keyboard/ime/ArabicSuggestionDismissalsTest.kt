package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicSuggestionDismissalsTest {
    @Test fun typingOnwardHidesVisiblePhraseImmediatelyAndOnlyCountsItOncePerAttempt() {
        val dismissals = ArabicSuggestionDismissals()
        val phrase = "كيف حالك"
        dismissals.display("", listOf(phrase, "كيف أخبارك", "كيف"))

        assertTrue(dismissals.dismissVisibleExcept())
        assertTrue(phrase in dismissals.hiddenPhrases())
        assertEquals(1, dismissals.dismissalCounts()[phrase])

        // Re-rendering a stale row is not a new explicit dismissal.
        dismissals.display("", listOf(phrase, "كيف أخبارك"))
        assertFalse(dismissals.dismissVisibleExcept())
        assertEquals(1, dismissals.dismissalCounts()[phrase])
    }

    @Test fun acceptingAnotherSuggestionDismissesOnlyOtherPhrases() {
        val dismissals = ArabicSuggestionDismissals()
        dismissals.display("أنا ", listOf("كيف حالك", "كيف أخبارك"))

        assertTrue(dismissals.dismissVisibleExcept("كيف أخبارك"))
        assertTrue("كيف حالك" in dismissals.hiddenPhrases())
        assertFalse("كيف أخبارك" in dismissals.hiddenPhrases())
    }

    @Test fun tenthExplicitDismissalBlocksPhraseAcrossFutureAttempts() {
        val dismissals = ArabicSuggestionDismissals()
        repeat(10) {
            dismissals.display("context-$it", listOf("كيف حالك"))
            assertTrue(dismissals.dismissVisibleExcept())
            dismissals.finishAttempt()
        }

        assertEquals(10, dismissals.dismissalCounts()["كيف حالك"])
        dismissals.display("new context", listOf("كيف حالك"))
        assertTrue("كيف حالك" in dismissals.hiddenPhrases())
        // The capped phrase is filtered from visible suggestions, so it cannot accrue another dismissal.
        assertFalse(dismissals.dismissVisibleExcept())
        assertEquals(10, dismissals.dismissalCounts()["كيف حالك"])
    }

    @Test fun selectingOrTypingAWordBoundaryCanStartANewAttempt() {
        val dismissals = ArabicSuggestionDismissals()
        dismissals.display("", listOf("كيف حالك"))
        dismissals.dismissVisibleExcept()
        dismissals.finishAttempt()
        dismissals.display("كيف ", listOf("كيف حالك"))
        assertFalse("كيف حالك" in dismissals.hiddenPhrases())
        assertEquals(1, dismissals.dismissalCounts()["كيف حالك"])
    }
}
