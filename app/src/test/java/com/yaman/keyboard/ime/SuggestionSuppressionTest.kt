package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionSuppressionTest {
    @Test fun deletionHidesOnlyInTheCurrentContextAndReappearsAfterContextChanges() {
        val state = SuggestionSuppressionState()
        state.updateContext("كيف")
        state.suppress("اليوم")
        assertTrue(state.isSuppressed("اليوم"))

        state.updateContext("كيف")
        assertTrue(state.isSuppressed("اليوم"))
        state.updateContext("كيف العمل")
        assertFalse(state.isSuppressed("اليوم"))

        state.updateContext("كيف")
        assertFalse(state.isSuppressed("اليوم"))
    }

    @Test fun typingTheFullDeletedPhraseMakesItEligibleAgain() {
        val state = SuggestionSuppressionState()
        state.updateContext("كيف")
        state.suppress("في المدرسة اليوم")
        state.clearIfWritten("كيف في المدرسة اليوم")
        assertFalse(state.isSuppressed("في المدرسة اليوم"))
    }

    @Test fun contextKeyIgnoresTheWordCurrentlyBeingTypedAndUsesLanguageWindow() {
        assertEquals("كيف", suggestionContextKey("كيف ت", Lang.AR))
        assertEquals("كيف اليوم", suggestionContextKey("كيف اليوم ", Lang.AR))
        assertEquals("how are", suggestionContextKey("we say how are ", Lang.EN))
    }
}
