package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardHistoryCapacityTest {
    @Test
    fun offersTheFourRequestedCapacities() {
        assertEquals(listOf(10, 100, 1_000, ClipboardHistoryCapacity.UNLIMITED), ClipboardHistoryCapacity.options)
    }

    @Test
    fun keepsOneHundredAsTheExistingDefaultAndNormalizesUnsupportedValues() {
        assertEquals(100, ClipboardHistoryCapacity.DEFAULT_LIMIT)
        assertEquals(100, ClipboardHistoryCapacity.normalize(-1))
        assertEquals(100, ClipboardHistoryCapacity.normalize(50))
        assertEquals(ClipboardHistoryCapacity.UNLIMITED, ClipboardHistoryCapacity.normalize(0))
    }

    @Test
    fun trimsOldestUnpinnedItemsToTheSelectedLimit() {
        val items = mutableListOf("old-1", "pinned", "old-2", "3", "4", "5", "6", "7", "8", "9", "new")
        val pinned = setOf("pinned")

        ClipboardHistoryCapacity.trimToLimit(items, 10) { it in pinned }

        assertEquals(listOf("pinned", "old-2", "3", "4", "5", "6", "7", "8", "9", "new"), items)
    }

    @Test
    fun pinnedItemsCanExceedTheLimitAndUnlimitedKeepsEveryItem() {
        val allPinned = mutableListOf("first", "second", "third")
        ClipboardHistoryCapacity.trimToLimit(allPinned, 10) { true }
        assertEquals(listOf("first", "second", "third"), allPinned)

        val unlimited = mutableListOf("first", "second", "third")
        ClipboardHistoryCapacity.trimToLimit(unlimited, ClipboardHistoryCapacity.UNLIMITED) { false }
        assertEquals(listOf("first", "second", "third"), unlimited)
    }
}
