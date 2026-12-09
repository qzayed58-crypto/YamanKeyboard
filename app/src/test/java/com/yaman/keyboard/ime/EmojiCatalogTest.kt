package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiCatalogTest {
    @Test fun recentHistoryAcceptsSingleEmojiGraphemesAndRejectsCompositeItems() {
        assertTrue(isSingleRecentEmoji("🌹"))
        assertTrue(isSingleRecentEmoji("🇸🇦"))
        assertTrue(isSingleRecentEmoji("👨‍👩‍👧‍👦"))
        assertFalse(isSingleRecentEmoji("🌹🌷"))
        assertFalse(isSingleRecentEmoji("♡♡"))
        assertFalse(isSingleRecentEmoji(EmojiItem("🌹 🌷", "🌹", "🌷")))
    }

    @Test fun repeatingOneEmojiKeepsTheOriginalSingleItemEligibleForRecents() {
        val repeatedInsertion = EmojiItem("🌹".repeat(10), "🌹")
        val compositeItem = EmojiItem("🌹 🌷", "🌹", "🌷")

        assertTrue(isSingleRecentEmoji(repeatedInsertion))
        assertFalse(isSingleRecentEmoji(compositeItem))
    }

    @Test fun selectedCompositeItemsMoveToTheFrontOfTheirOwnSectionOnly() {
        val first = EmojiItem("🌹", "🌹")
        val second = EmojiItem("🌹🌷", "🌹🌷")
        val third = EmojiItem("🌸🌼", "🌸🌼")
        assertEquals(listOf(third, first, second), reorderCompositeEmojiItems(listOf(first, second, third), listOf(emojiItemOrderKey(third))))
    }

    @Test fun spacedEmojiSequencesGetVisibleSeparatorsWithoutChangingInsertedText() {
        val packageText = "🌹🌹🌹🌹🌹"
        assertEquals("🌹 🌹 🌹 🌹 🌹", spacedEmojiSequence(packageText))
        assertNotEquals(packageText, spacedEmojiSequence(packageText))
    }

    @Test fun flowersUseTwoColumnsAndNewFlowerPairsGetOneFullRow() {
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.PACKAGES))
        assertEquals(8, emojiGridColumnCount(EmojiGridStyle.STANDARD))
        assertEquals(4, emojiGridColumnCount(EmojiGridStyle.PAIRS))
        assertEquals(2, emojiGridColumnCount(EmojiGridStyle.FLOWERS))
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.FLOWER_PAIRS))
        assertEquals(EmojiGridStyle.FLOWERS, emojiGridStyleFor("flowers", false, false))
        assertEquals(EmojiGridStyle.FLOWER_PAIRS, emojiGridStyleFor("flowers", true, false))
        assertEquals(EmojiGridStyle.PACKAGES, emojiGridStyleFor("flowers", false, true))
        assertEquals(EmojiGridStyle.STANDARD, emojiGridStyleFor("smileys", false, false))
        assertEquals(EmojiGridStyle.PACKAGES, emojiGridStyleFor("hearts", false, true))
        assertEquals(EmojiGridStyle.PAIRS, emojiGridStyleFor("brackets", true, true))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PACKAGES))
        assertEquals(2, emojiGridCellMaxLines(EmojiGridStyle.PAIRS))
        assertEquals(1, emojiGridCellMaxLines(EmojiGridStyle.STANDARD))
        assertEquals(1, emojiGridCellMaxLines(EmojiGridStyle.FLOWER_PAIRS))
    }

    @Test fun ibdaaAndRumoozAreAdjacentAfterRecentAndBeforeFlowers() {
        assertEquals("recent", EmojiCatalog.categories[0].id)
        assertEquals("ibdaa", EmojiCatalog.categories[1].id)
        assertEquals("إبداع", EmojiCatalog.categories[1].nameAr)
        assertEquals("rumooz", EmojiCatalog.categories[2].id)
        assertEquals("زخارف", EmojiCatalog.categories[2].nameAr)
        assertEquals("flowers", EmojiCatalog.categories[3].id)
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.DECORATIONS))
        assertEquals(8, emojiGridCellMaxLines(EmojiGridStyle.DECORATIONS))
    }

    @Test fun decorationParserSkipsPreambleAndKeepsExactMultilineInsertionPayloads() {
        val sections = parseDecorationSections(
            "1000 زخرفة ووجوه رموز — انسخ ما يعجبك\n==============================\n\n### وجوه بالزهور ###\n✿(◕‿◕)✿\n\n    ╔══╗\n    ║  ║\n    ╚══╝\n\n### فواصل وزخارف ###\n┈┈ ✿ ┈┈",
        )

        assertEquals(listOf("وجوه بالزهور", "فواصل وزخارف"), sections.map { it.heading })
        assertEquals(2, sections[0].items.size)
        assertEquals(EmojiGridStyle.DECORATIONS, sections[0].style)
        assertEquals("    ╔══╗\n    ║  ║\n    ╚══╝", sections[0].items[1].label)
        assertEquals(sections[0].items[1].label, sections[0].items[1].before)
        assertEquals("┈┈ ✿ ┈┈", sections[1].items.single().before)
    }

    @Test fun repeatingAnEmojiOrPairRepeatsTheWholeInsertion() {
        assertEquals("🌹".repeat(10), repeatedEmojiInsertion("🌹", "", 10))
        assertEquals("()".repeat(20), repeatedEmojiInsertion("(", ")", 20))
        assertEquals("", repeatedEmojiInsertion("🌹", "", 0))
    }

    @Test fun emojiRepeatOrientationDefaultsToHorizontalAndReadsSavedChoices() {
        assertEquals(EmojiRepeatOrientation.HORIZONTAL, EmojiRepeatOrientation.fromStoredValue(null))
        assertEquals(EmojiRepeatOrientation.HORIZONTAL, EmojiRepeatOrientation.fromStoredValue("unknown"))
        assertEquals(EmojiRepeatOrientation.VERTICAL, EmojiRepeatOrientation.fromStoredValue("vertical"))
        assertEquals(EmojiRepeatOrientation.HORIZONTAL, EmojiRepeatOrientation.fromStoredValue("horizontal"))
    }

    @Test fun verticalEmojiRepeatPlacesEachSingleOrDecoratedItemOnItsOwnLine() {
        assertEquals("🌹\n🌹\n🌹", repeatedEmojiInsertion("🌹", "", 3, EmojiRepeatOrientation.VERTICAL))
        assertEquals("()\n()", repeatedEmojiInsertion("(", ")", 2, EmojiRepeatOrientation.VERTICAL))
        assertEquals(
            "✿(◕‿◕)✿\n✿(◕‿◕)✿",
            repeatedEmojiInsertion("✿(◕‿◕)✿", "", 2, EmojiRepeatOrientation.VERTICAL),
        )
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
