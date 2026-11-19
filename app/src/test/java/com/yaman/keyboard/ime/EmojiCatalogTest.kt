package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EmojiCatalogTest {
    @Test fun spacedEmojiSequencesGetVisibleSeparatorsWithoutChangingInsertedText() {
        val packageText = "🌹🌹🌹🌹🌹"
        assertEquals("🌹 🌹 🌹 🌹 🌹", spacedEmojiSequence(packageText))
        assertNotEquals(packageText, spacedEmojiSequence(packageText))
    }

    @Test fun referenceFlowersUseEightColumnsAndTheirPackagesUseTwoColumnsOnly() {
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.PACKAGES))
        assertEquals(2, emojiGridColumnCount(EmojiGridStyle.FLOWER_PACKAGES))
        assertEquals(8, emojiGridColumnCount(EmojiGridStyle.STANDARD))
        assertEquals(4, emojiGridColumnCount(EmojiGridStyle.PAIRS))
        assertEquals(EmojiGridStyle.STANDARD, emojiGridStyleFor("flowers", false, false))
        assertEquals(EmojiGridStyle.PAIRS, emojiGridStyleFor("flowers", true, false))
        assertEquals(EmojiGridStyle.FLOWER_PACKAGES, emojiGridStyleFor("flowers", false, true))
        assertEquals(EmojiGridStyle.STANDARD, emojiGridStyleFor("smileys", false, false))
        assertEquals(EmojiGridStyle.PACKAGES, emojiGridStyleFor("hearts", false, true))
        assertEquals(EmojiGridStyle.PAIRS, emojiGridStyleFor("brackets", true, true))
        assertEquals(1, emojiGridCellMaxLines(EmojiGridStyle.FLOWER_PACKAGES))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PACKAGES))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PAIRS))
        assertEquals(1, emojiGridCellMaxLines(EmojiGridStyle.STANDARD))
    }

    @Test fun repeatingAnEmojiOrPairRepeatsTheWholeInsertion() {
        assertEquals("🌹".repeat(10), repeatedEmojiInsertion("🌹", "", 10))
        assertEquals("()".repeat(20), repeatedEmojiInsertion("(", ")", 20))
        assertEquals("", repeatedEmojiInsertion("🌹", "", 0))
    }

    @Test fun repeatPopupOffersTheFourRequestedCountsInOrder() {
        assertEquals(listOf(10, 20, 50, 100), EMOJI_REPEAT_COUNTS)
    }

    @Test fun displaySpacingDoesNotChangeTheEmojiInsertionPayload() {
        val packageText = "🌹🌹🌹🌹🌹"
        val item = EmojiItem(spacedEmojiSequence(packageText), packageText)
        assertEquals("🌹 🌹 🌹 🌹 🌹", item.label)
        assertEquals(packageText, item.before)
    }

    @Test fun combinedEmojiStayTogetherWhenAddingVisualSeparators() {
        assertEquals("🇸🇦 👨‍👩‍👧‍👦", spacedEmojiSequence("🇸🇦👨‍👩‍👧‍👦"))
    }
}
