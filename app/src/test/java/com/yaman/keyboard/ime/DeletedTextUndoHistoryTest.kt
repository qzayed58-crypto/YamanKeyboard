package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeletedTextUndoHistoryTest {
    @Test
    fun restoresRepeatedBackspacesInOriginalOrder() {
        val history = DeletedTextUndoHistory(retentionMs = 60_000L)
        history.recordDeletedText("c", 10L)
        history.recordDeletedText("b", 20L)
        history.recordDeletedText("a", 30L)

        assertEquals("a", history.consumeNext(40L))
        assertEquals("b", history.consumeNext(40L))
        assertEquals("c", history.consumeNext(40L))
        assertNull(history.consumeNext(40L))
    }

    @Test
    fun restoresEachChunkFromItsFirstCodePointAndKeepsNewestDeletionOnTop() {
        val history = DeletedTextUndoHistory(retentionMs = 60_000L)
        history.recordDeletedText("old", 100L)

        assertEquals("o", history.consumeNext(101L))
        history.recordDeletedText("xy", 102L)
        assertEquals("x", history.consumeNext(103L))
        assertEquals("y", history.consumeNext(103L))
        assertEquals("l", history.consumeNext(103L))
        assertEquals("d", history.consumeNext(103L))
        assertNull(history.consumeNext(103L))
    }

    @Test
    fun keepsDeletionAvailableAtExactlyOneMinuteButExpiresItAfterward() {
        val history = DeletedTextUndoHistory(retentionMs = 60_000L)
        history.recordDeletedText("x", 1_000L)

        assertEquals("x", history.peekNext(61_000L))
        assertNull(history.peekNext(61_001L))
        assertEquals(0, history.pendingCodePointCount(61_001L))
    }

    @Test
    fun preservesSupplementaryUnicodeCodePointsAsWholeUnits() {
        val history = DeletedTextUndoHistory(retentionMs = 60_000L)
        history.recordDeletedText("😀a", 0L)

        assertEquals("😀", history.consumeNext(1L))
        assertEquals("a", history.consumeNext(1L))
    }
}
