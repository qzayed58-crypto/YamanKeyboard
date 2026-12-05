package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardDeleteUndoStateTest {
    @Test
    fun snapshotCanBeRestoredUntilTheOneHourDeadline() {
        val state = ClipboardDeleteUndoState()
        state.begin("deleted-items", nowMillis = 10_000L)

        assertTrue(state.isPending)
        assertEquals(ClipboardDeleteUndoState.DEFAULT_RETENTION_MILLIS, state.remainingMillis(10_000L))
        assertEquals("deleted-items", state.restore(10_000L + ClipboardDeleteUndoState.DEFAULT_RETENTION_MILLIS - 1L))
        assertFalse(state.isPending)
    }

    @Test
    fun expiryAtTheDeadlineMakesTheSnapshotUnrecoverable() {
        val state = ClipboardDeleteUndoState()
        state.begin("deleted-items", nowMillis = 0L)
        val deadline = ClipboardDeleteUndoState.DEFAULT_RETENTION_MILLIS

        assertNull(state.restore(deadline))
        assertFalse(state.isPending)
        assertEquals(0L, state.remainingMillis(deadline))
    }

    @Test
    fun permanentDeleteClearsTheSnapshotImmediately() {
        val state = ClipboardDeleteUndoState()
        state.begin("deleted-items", nowMillis = 0L)

        state.clear()

        assertFalse(state.isPending)
        assertNull(state.restore(1L))
    }

    @Test
    fun persistedSnapshotIsRejectedAfterItsDeadline() {
        val state = ClipboardDeleteUndoState()

        assertFalse(state.restorePersisted("deleted-items", expiresAt = 100L, nowMillis = 100L))
        assertFalse(state.isPending)
    }
}
