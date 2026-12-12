package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardHistoryDisplayPolicyTest {
    @Test
    fun openingClipboardShowsAtMostTenMostRecentEntries() {
        val newestFirst = (250 downTo 1).toList()
        val newestFirstOrder = compareByDescending<Int> { it }

        assertEquals(emptyList<Int>(), ClipboardHistoryDisplayPolicy.topEntries(emptyList(), newestFirstOrder))
        assertEquals(
            (10 downTo 1).toList(),
            ClipboardHistoryDisplayPolicy.topEntries((10 downTo 1).toList(), newestFirstOrder),
        )
        assertEquals(
            (11 downTo 2).toList(),
            ClipboardHistoryDisplayPolicy.topEntries((11 downTo 1).toList(), newestFirstOrder),
        )
        assertEquals(
            (250 downTo 241).toList(),
            ClipboardHistoryDisplayPolicy.topEntries(newestFirst, newestFirstOrder),
        )
        assertEquals(250, newestFirst.size)
    }

    @Test
    fun boundedSelectionMatchesPinnedThenNewestOrderingAndPreservesTies() {
        data class Entry(val name: String, val pinned: Boolean, val time: Long)

        val entries = listOf(
            Entry("unpinned-new", false, 100L),
            Entry("pinned-old-first", true, 10L),
            Entry("pinned-new", true, 20L),
            Entry("pinned-old-second", true, 10L),
            Entry("unpinned-older", false, 50L),
        ) + (1..30).map { Entry("unpinned-$it", false, it.toLong()) }
        val originalOrder = entries.toList()
        val order = compareByDescending<Entry> { it.pinned }.thenByDescending { it.time }

        assertEquals(entries.sortedWith(order).take(10), ClipboardHistoryDisplayPolicy.topEntries(entries, order))
        assertEquals(originalOrder, entries)
    }
}
