package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EmojiCatalogTest {
    @Test fun flowerPackagesGetVisibleSeparatorsWithoutChangingInsertedText() {
        val packageText = "🌹🌹🌹🌹🌹"
        assertEquals("🌹 🌹 🌹 🌹 🌹", spacedEmojiSequence(packageText))
        assertNotEquals(packageText, spacedEmojiSequence(packageText))
    }

    @Test fun referenceFlowerPackagesUseTwoColumnsWithoutChangingOtherPackages() {
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.PACKAGES))
        assertEquals(2, emojiGridColumnCount(EmojiGridStyle.FLOWER_PACKAGES))
        assertEquals(8, emojiGridColumnCount(EmojiGridStyle.STANDARD))
        assertEquals(4, emojiGridColumnCount(EmojiGridStyle.PAIRS))
        assertEquals(EmojiGridStyle.FLOWER_PACKAGES, emojiGridStyleFor("flowers", false, true))
        assertEquals(EmojiGridStyle.PACKAGES, emojiGridStyleFor("hearts", false, true))
        assertEquals(EmojiGridStyle.PAIRS, emojiGridStyleFor("flowers", true, true))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PACKAGES))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.FLOWER_PACKAGES))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PAIRS))
        assertEquals(1, emojiGridCellMaxLines(EmojiGridStyle.STANDARD))
    }

    @Test fun displaySpacingDoesNotChangeThePackageInsertionPayload() {
        val packageText = "🌹🌹🌹🌹🌹"
        val item = EmojiItem(spacedEmojiSequence(packageText), packageText)
        assertEquals("🌹 🌹 🌹 🌹 🌹", item.label)
        assertEquals(packageText, item.before)
    }

    @Test fun combinedEmojiStayTogetherWhenAddingVisualSeparators() {
        assertEquals("🇸🇦 👨‍👩‍👧‍👦", spacedEmojiSequence("🇸🇦👨‍👩‍👧‍👦"))
    }
}
