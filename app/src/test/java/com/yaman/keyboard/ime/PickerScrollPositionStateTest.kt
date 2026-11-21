package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class PickerScrollPositionStateTest {
    @Test
    fun emojiContentPositionIsPreservedIndependentlyPerCategory() {
        val state = PickerScrollPositionState()

        state.rememberEmojiContentScrollY("animals", 612)
        state.rememberEmojiContentScrollY("symbols", 148)

        assertEquals(612, state.emojiContentScrollY("animals"))
        assertEquals(148, state.emojiContentScrollY("symbols"))
        assertEquals(0, state.emojiContentScrollY("recent"))
    }

    @Test
    fun emojiCategoryStripOffsetIsRetainedAcrossSectionChanges() {
        val state = PickerScrollPositionState()

        state.rememberEmojiCategoryStripScrollX(438)
        state.rememberEmojiContentScrollY("symbols", 285)

        assertEquals(438, state.emojiCategoryStripScrollX)
        assertEquals(285, state.emojiContentScrollY("symbols"))
    }

    @Test
    fun quranListPositionIsRetainedAcrossVerseInsertionRefreshes() {
        val state = PickerScrollPositionState()

        state.rememberQuranListScrollY(1240)

        assertEquals(1240, state.quranListScrollY)
    }

    @Test
    fun invalidNegativeOffsetsAreClampedToTheTop() {
        val state = PickerScrollPositionState()

        state.rememberEmojiContentScrollY("flowers", -5)
        state.rememberEmojiCategoryStripScrollX(-8)
        state.rememberQuranListScrollY(-11)

        assertEquals(0, state.emojiContentScrollY("flowers"))
        assertEquals(0, state.emojiCategoryStripScrollX)
        assertEquals(0, state.quranListScrollY)
    }

    @Test
    fun emojiGridIsNotRebuiltForInsertionInTheSameCategory() {
        assertEquals(
            false,
            shouldRebuildEmojiGrid("animals", "animals", emptyList(), listOf("😀")),
        )
    }

    @Test
    fun emojiGridIsRebuiltWhenCategoryChanges() {
        assertEquals(
            true,
            shouldRebuildEmojiGrid("animals", "symbols", emptyList(), emptyList()),
        )
    }

    @Test
    fun recentEmojiGridIsRebuiltOnlyWhenItsItemsChange() {
        assertEquals(
            false,
            shouldRebuildEmojiGrid("recent", "recent", listOf("😀"), listOf("😀")),
        )
        assertEquals(
            true,
            shouldRebuildEmojiGrid("recent", "recent", listOf("😀"), listOf("😃")),
        )
    }
}
