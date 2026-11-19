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

    @Test fun combinedEmojiStayTogetherWhenAddingVisualSeparators() {
        assertEquals("🇸🇦 👨‍👩‍👧‍👦", spacedEmojiSequence("🇸🇦👨‍👩‍👧‍👦"))
    }
}
