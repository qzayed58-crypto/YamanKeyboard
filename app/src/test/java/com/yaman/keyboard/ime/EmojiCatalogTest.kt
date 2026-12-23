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

    @Test fun firstEmojiSectionsAreRecentFacesHandsDrawingsHeartsThenAnimals() {
        // الظاهرة أولاً: الأخيرة، الوجوه، الأيدي، إبداع، القلوب قبل الحيوانات.
        assertEquals(
            listOf("recent", "smileys", "people", "ibdaa", "hearts", "animals"),
            EmojiCatalog.categories.take(6).map { it.id },
        )
        assertEquals("إبداع", EmojiCatalog.categories[3].nameAr)
        assertEquals("القلوب", EmojiCatalog.categories[4].nameAr)
        assertEquals(1, emojiGridColumnCount(EmojiGridStyle.DECORATIONS))
        assertEquals(8, emojiGridCellMaxLines(EmojiGridStyle.DECORATIONS))
    }

    @Test fun savedOrderIsReorderedToFirstSectionsKeepingTheRest() {
        val byId = EmojiCatalog.categories.associateBy { it.id }
        val saved = listOf("animals", "misc", "hearts", "recent", "food", "people", "ibdaa", "smileys")
            .mapNotNull { byId[it] }
        assertEquals(
            listOf("recent", "smileys", "people", "ibdaa", "hearts", "animals", "misc", "food"),
            orderedEmojiCategoriesFirst(saved).map { it.id },
        )
    }

    @Test fun flowersMoveFromAnimalsToHearts() {
        val groups = mapOf(
            "animals" to listOf(
                EmojiSection("", EmojiGridStyle.STANDARD, listOf("🐱", "🐶", "🪱", "🦠", "💐", "🌸", "🌹", "🌷", "🌱", "🌳", "🍄").map { EmojiItem(it, it) }),
            ),
            "hearts" to listOf(
                EmojiSection("قلوب ملونة (إيموجي)", EmojiGridStyle.STANDARD, listOf(EmojiItem("❤️", "❤️"))),
            ),
        )
        val moved = moveAnimalFlowersToHearts(groups)
        assertEquals(listOf("🐱", "🐶", "🪱", "🦠"), moved.getValue("animals").flatMap { it.items }.map { it.before })
        val hearts = moved.getValue("hearts")
        assertEquals("ورود ونباتات", hearts.last().heading)
        assertEquals(listOf("💐", "🌸", "🌹", "🌷", "🌱", "🌳", "🍄"), hearts.last().items.map { it.before })
    }

    @Test fun heartsAreRedHeartForHeartsAndFlowersSquaresAndArrowsLeave() {
        // القلب الأحمر للقلوب والورود، والمربعات قسم خاص، والأسهم في الرسوم.
        assertEquals("❤️", EmojiCatalog.categories[4].icon)
        val squaresCategory = EmojiCatalog.categories.first { it.id == "squares" }
        assertEquals("مربعات", squaresCategory.nameAr)
        assertEquals("🟥", squaresCategory.icon)
        assertEquals("🔣", EmojiCatalog.categories.first { it.id == "symbols" }.icon)
        fun section(heading: String, vararg items: String) =
            EmojiSection(heading, EmojiGridStyle.STANDARD, items.map { EmojiItem(it, it) })
        val groups = mapOf(
            "hearts" to listOf(
                section("رسوم بخط خارجي فقط", "♡", "□", "▢", "☆", "◁"),
                section("قلب بخط خارجي فقط (بلا تعبئة)", "♡", "🤍"),
                section("قلوب ملونة (إيموجي)", "❤️", "🩷", "💔"),
                section("ورود ونباتات", "🌹", "🌸"),
            ),
            "symbols" to listOf(section("", "⚠️", "⬆️", "➡️", "🔙", "🟥", "⬛", "🔲", "✅")),
            "draw" to listOf(section("أسهم", "←", "→"), section("أشكال هندسية", "■")),
        )
        val organized = organizeHeartsSquaresArrows(groups)
        val hearts = organized.getValue("hearts")
        assertEquals(
            listOf("قلوب ملونة (إيموجي)", "قلب بخط خارجي فقط (بلا تعبئة)", "ورود ونباتات"),
            hearts.map { it.heading },
        )
        assertEquals(listOf("❤️", "🩷", "💔", "♡", "🤍", "🌹", "🌸"), hearts.flatMap { it.items }.map { it.before })
        assertEquals(
            listOf("🟥", "⬛", "🔲", "□", "▢"),
            organized.getValue("squares").flatMap { it.items }.map { it.before },
        )
        assertEquals(listOf("⚠️", "✅"), organized.getValue("symbols").flatMap { it.items }.map { it.before })
        assertEquals(
            listOf("←", "→", "◁", "⬆️", "➡️", "🔙"),
            organized.getValue("draw").first { it.heading == "أسهم" }.items.map { it.before },
        )
        assertEquals(
            listOf("■", "☆"),
            organized.getValue("draw").first { it.heading == "أشكال هندسية" }.items.map { it.before },
        )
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

    @Test fun crossesAndChristmasTreeAreRemovedEverywhereAndHeartsUnified() {
        // الصلبان وأشباهها وشجرة الكريسمس محذوفة أينما كانت، والقلوب في مكان واحد.
        fun section(heading: String, vararg items: String) =
            EmojiSection(heading, EmojiGridStyle.STANDARD, items.map { EmojiItem(it, it) })
        val groups = mapOf(
            "smileys" to listOf(section("", "😀", "❤️", "🩷", "🥰")),
            "hearts" to listOf(section("قلوب ملونة (إيموجي)", "❤️", "🩷")),
            "symbols" to listOf(section("", "✝️", "☦️", "🛐", "✅")),
            "draw" to listOf(section("زخارف ونجوم", "✙", "✚", "✝", "✠", "❣", "❦", "✋")),
            "misc" to listOf(section("رموز متنوعة", "☦", "☨", "☩", "♰", "♱", "☥", "⚜", "⛪", "⛨", "♥", "♡")),
            "punct" to listOf(section("علامات الترقيم والكتابة", "†", "‡", "⁜", "؟")),
            "activities" to listOf(section("", "🎄", "♥️", "⚽")),
            "people" to listOf(section("", "🧑‍🎄", "✋")),
            "travel" to listOf(section("", "⛪", "✈️")),
            "objects" to listOf(section("", "⛑️", "💡")),
            "flowers" to listOf(section("رفاق الحديقة", "🦋", "🐝", "🌹")),
            "animals" to listOf(section("", "🦋", "🐝", "🐱")),
        )
        val cleaned = removeCrossesAndChristmasTree(unifyEmojiSections(groups))
        fun items(category: String) = cleaned[category].orEmpty().flatMap { it.items }.map { it.before }
        assertEquals(listOf("😀", "🥰"), items("smileys"))
        assertEquals(listOf("✅"), items("symbols"))
        assertEquals(emptyList<String>(), items("draw"))
        assertEquals(emptyList<String>(), items("misc"))
        assertEquals(listOf("؟"), items("punct"))
        assertEquals(listOf("⚽"), items("activities"))
        assertEquals(listOf("✋"), items("people"))
        assertEquals(listOf("✈️"), items("travel"))
        assertEquals(listOf("💡"), items("objects"))
        assertEquals(listOf("🌹"), items("flowers"))
        assertEquals(listOf("🦋", "🐝", "🐱"), items("animals"))
        val hearts = cleaned.getValue("hearts")
        assertEquals("قلوب مرسومة", hearts.last().heading)
        assertEquals(listOf("❤️", "🩷", "♥️", "❣", "❦", "♡"), items("hearts"))
        assertTrue(BANNED_CROSS_EMOJIS.all(::isBannedCrossEmoji))
        assertTrue(isBannedCrossEmoji("🧑‍🎄"))
        assertFalse(isBannedCrossEmoji("❤️"))
    }

    @Test fun nonIslamicReligiousRemovedIslamicAndFlowersAndRecognizedAdded() {
        // كل رمز ديني غير الإسلام محذوف، ورموز الإسلام والورود وأحدث
        // إيموجي معترف به مضافة في أقسامها.
        fun section(heading: String, vararg items: String) =
            EmojiSection(heading, EmojiGridStyle.STANDARD, items.map { EmojiItem(it, it) })
        val groups = mapOf(
            "people" to listOf(section("", "🎅", "🤶", "👼", "🙏", "🧘", "🤲", "🧕")),
            "smileys" to listOf(section("", "😇", "😈", "👿", "👹", "👺", "👻", "😀")),
            "symbols" to listOf(section("", "✡️", "🔯", "🕎", "🕉️", "☸️", "☯️", "🪯", "⚛️", "☮️", "☪️", "✅")),
            "travel" to listOf(section("", "🕍", "🛕", "⛩️", "💒", "🕌", "🕋", "🌙", "✈️")),
            "objects" to listOf(section("", "🪔", "🔱", "🗿", "📿", "📖", "💡")),
            "activities" to listOf(section("", "🎃", "🎄", "⚽")),
            "misc" to listOf(section("رموز متنوعة", "☬", "卐", "卍", "☥", "☆")),
            "hearts" to listOf(section("قلوب ملونة (إيموجي)", "❤️", "🌹")),
            "food" to listOf(section("", "🍎")),
            "flags" to listOf(section("", "🇸🇦")),
        )
        val cleaned = removeNonIslamicReligiousEmojis(addIslamicFlowersAndRecognizedEmojis(groups))
        fun items(category: String) = cleaned[category].orEmpty().flatMap { it.items }.map { it.before }
        assertEquals(listOf("🤲", "🧕"), items("people"))
        assertEquals(listOf("😀", "🫩"), items("smileys"))
        assertEquals(listOf("🕌", "🕋", "🌙", "✈️"), items("travel"))
        assertEquals(listOf("📿", "📖", "💡", "🪉", "🪏", "🫟", "🫆"), items("objects"))
        assertEquals(listOf("⚽"), items("activities"))
        assertEquals(listOf("☆"), items("misc"))
        assertEquals(listOf("🍎", "🫜"), items("food"))
        assertEquals(listOf("🇸🇦", "🇨🇶"), items("flags"))
        // رموز الإسلام مجمعة أول الرموز، ولا تكرار للهلال والنجمة فيها.
        val symbols = cleaned.getValue("symbols")
        assertEquals("إسلامية", symbols.first().heading)
        assertEquals(ISLAMIC_EMOJIS, symbols.first().items.map { it.before })
        assertEquals(listOf("✅"), symbols.drop(1).flatMap { it.items }.map { it.before })
        assertEquals(1, items("symbols").count { it == "☪️" })
        // الورود الأخرى في القلوب بعد الورود الموجودة.
        assertEquals(listOf("❤️", "🌹") + EXTRA_FLOWER_EMOJIS, items("hearts"))
        assertTrue(BANNED_NON_ISLAMIC_RELIGIOUS_EMOJIS.all(::isBannedNonIslamicReligiousEmoji))
        assertTrue(isBannedNonIslamicReligiousEmoji("🎅"))
        assertTrue(isBannedNonIslamicReligiousEmoji("✡️"))
        assertFalse(isBannedNonIslamicReligiousEmoji("☪️"))
        assertFalse(isBannedNonIslamicReligiousEmoji("🌙"))
        assertFalse(isBannedNonIslamicReligiousEmoji("🕌"))
        assertFalse(isBannedNonIslamicReligiousEmoji("🕋"))
        assertFalse(isBannedNonIslamicReligiousEmoji("📿"))
        assertFalse(isBannedNonIslamicReligiousEmoji("🤲"))
    }
}
