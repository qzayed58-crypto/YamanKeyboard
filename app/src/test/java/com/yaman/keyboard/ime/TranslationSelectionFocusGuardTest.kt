package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationSelectionFocusGuardTest {
    @Test fun consumesOnlyTheExpectedProgrammaticHostSelection() {
        val guard = TranslationSelectionFocusGuard()
        guard.expect(12, 12, nowMs = 100)

        assertTrue(guard.consumeIfExpected(12, 12, nowMs = 101))
        assertFalse(guard.consumeIfExpected(13, 13, nowMs = 102))
        assertFalse(guard.consumeIfExpected(12, 12, nowMs = 103))
    }

    @Test fun unrelatedHostSelectionRemainsVisibleToTheFocusController() {
        val guard = TranslationSelectionFocusGuard()
        guard.expect(20, 20, nowMs = 100)

        assertFalse(guard.consumeIfExpected(4, 4, nowMs = 101))
        assertTrue(guard.consumeIfExpected(20, 20, nowMs = 102))
    }

    @Test fun expectedSelectionExpiresSoLaterUserChangesAreNotSuppressed() {
        val guard = TranslationSelectionFocusGuard(lifetimeMs = 25)
        guard.expect(8, 8, nowMs = 100)

        assertFalse(guard.consumeIfExpected(8, 8, nowMs = 126))
    }
}
