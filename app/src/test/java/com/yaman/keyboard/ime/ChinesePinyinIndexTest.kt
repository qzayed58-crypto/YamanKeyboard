package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinesePinyinIndexTest {
    private val index = ChinesePinyinIndex(
        listOf(
            ChinesePinyinRecord("吗", "ma5"),
            ChinesePinyinRecord("妈", "ma1"),
            ChinesePinyinRecord("麻", "ma2"),
            ChinesePinyinRecord("马", "ma3"),
            ChinesePinyinRecord("骂", "ma4"),
            ChinesePinyinRecord("妈妈", "ma1 ma1"),
            ChinesePinyinRecord("麻烦", "ma2 fan2"),
            ChinesePinyinRecord("马上", "ma3 shang4"),
            ChinesePinyinRecord("骂人", "ma4 ren2"),
            ChinesePinyinRecord("嘛", "ma5"),
            ChinesePinyinRecord("女", "nü3"),
            ChinesePinyinRecord("你好", "ni3 hao3"),
            ChinesePinyinRecord("尼好", "ni2 hao3"),
            ChinesePinyinRecord("你号", "ni3 hao4"),
            ChinesePinyinRecord("你", "ni3"),
            ChinesePinyinRecord("迷你", "mi2 ni3"),
            ChinesePinyinRecord("混合A", "ma1"),
        ),
    )
    private val continuationIndex = ChinesePinyinIndex(
        listOf(
            ChinesePinyinRecord("马", "ma3"),
            ChinesePinyinRecord("马路", "ma3 lu4"),
            ChinesePinyinRecord("马上", "ma3 shang4"),
            ChinesePinyinRecord("马车", "ma3 che1"),
            ChinesePinyinRecord("马匹", "ma3 pi3"),
            ChinesePinyinRecord("马达", "ma3 da2"),
            ChinesePinyinRecord("马术", "ma3 shu4"),
            ChinesePinyinRecord("马尾", "ma3 wei3"),
            ChinesePinyinRecord("上", "shang4"),
            ChinesePinyinRecord("行", "xing2"),
            ChinesePinyinRecord("行人", "xing2 ren2"),
            ChinesePinyinRecord("行业", "hang2 ye4"),
        ),
    )

    @Test fun unmarkedSingleSyllableShowsExactHomophonesAcrossTonesBeforeLongerWords() {
        assertEquals(
            listOf("妈", "麻", "马", "骂", "吗", "嘛", "妈妈"),
            index.suggest("ma", maxSuggestions = 7),
        )
        assertEquals(listOf("吗", "嘛"), index.suggest("ma5", maxSuggestions = 7))
    }

    @Test fun explicitToneNumberAndDiacriticFilterExactAndLongerCandidates() {
        assertEquals(listOf("马", "马上"), index.suggest("ma3", maxSuggestions = 7))
        assertEquals(listOf("马", "马上"), index.suggest("mǎ", maxSuggestions = 7))
        assertFalse(index.suggest("mà", maxSuggestions = 7).contains("马"))
    }

    @Test fun pinyinMatchesInternalOccurrencesAndAppliesToneAtThatOccurrence() {
        val unmarked = index.suggest("ni", maxSuggestions = 7)
        assertEquals("你", unmarked.first())
        assertTrue(unmarked.contains("迷你"))

        val thirdTone = index.suggest("nǐ", maxSuggestions = 7)
        assertTrue(thirdTone.containsAll(listOf("你", "你好", "你号", "迷你")))
        assertFalse(thirdTone.contains("尼好"))

        val secondTone = index.suggest("ní", maxSuggestions = 7)
        assertTrue(secondTone.contains("尼好"))
        assertFalse(secondTone.contains("你"))
    }

    @Test fun laterPagesContinueWithUniqueHanziAndHideNonHanziEntries() {
        val paging = ChinesePinyinIndex(
            listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸", "甲乙", "乙丙", "MixA")
                .map { ChinesePinyinRecord(it, "ni3") },
        )

        val first = paging.suggestPage("ni", offset = 0, pageSize = 7)
        val second = paging.suggestPage("ni", offset = 7, pageSize = 7)

        assertEquals(7, first.candidates.size)
        assertTrue(first.hasMore)
        assertEquals(5, second.candidates.size)
        assertFalse(second.hasMore)
        assertTrue(first.candidates.intersect(second.candidates).isEmpty())
        assertFalse((first.candidates + second.candidates).contains("MixA"))
    }

    @Test fun selectedCharacterResolvesItsSyllableFromAnIncompletePinyinPrefix() {
        assertEquals(ChinesePinyinSyllable("ma", 3), index.selectedSyllableFor("马", "m"))
    }

    @Test fun exactSingleSyllableMatchingRequiresTheWholeReadingAndHonorsTone() {
        assertTrue(index.isExactSingleSyllableMatch("你", "ni"))
        assertTrue(index.isExactSingleSyllableMatch("你", "nǐ"))
        assertFalse(index.isExactSingleSyllableMatch("你", "ní"))
        assertFalse(index.isExactSingleSyllableMatch("你好", "ni"))
    }

    @Test fun rememberedPinyinChoiceIsPrioritizedBeforeOtherCandidates() {
        val ordinary = index.suggest("ma", maxSuggestions = 7)
        val personalized = index.suggest("ma", maxSuggestions = 7, personalWords = listOf("马上"))

        assertEquals(7, personalized.size)
        assertEquals("马上", personalized.first())
        assertEquals(ordinary.filterNot { it == "马上" }.take(6), personalized.drop(1))
    }

    @Test fun selectingOneHanCharacterOffersCompatibleSingleCharacterContinuationsBeforeWords() {
        assertEquals(
            listOf("路", "上", "车", "匹", "达", "术", "尾"),
            continuationIndex.suggestFollowing("马", ChinesePinyinSyllable("ma", 3)),
        )

        val learned = continuationIndex.suggestFollowing(
            firstCharacter = "马",
            firstSyllable = ChinesePinyinSyllable("ma", 3),
            personalWords = listOf("马上"),
            preferredNext = ChinesePinyinNextChoice("shang4", "上"),
        )
        assertEquals(7, learned.size)
        assertEquals("上", learned.first())
        assertFalse(learned.contains("马上"))
        assertEquals(emptyList<String>(), continuationIndex.suggestFollowing("马", ChinesePinyinSyllable("ma", 2)))
        assertFalse(continuationIndex.suggestFollowing("行", ChinesePinyinSyllable("xing", 2)).contains("行业"))
        assertEquals(listOf("人", "行人"), continuationIndex.suggestFollowing("行", ChinesePinyinSyllable("xing", 2)))
        assertEquals(
            ChinesePinyinSyllable("shang", 4),
            continuationIndex.followingSyllable("马", ChinesePinyinSyllable("ma", 3), "上"),
        )
    }

    @Test fun aNewPinyinPrefixDisablesTheContinuationStateAndRestoresNormalPinyinMatching() {
        assertEquals("", suggestionPrefix("马", Lang.ZH))
        assertEquals("sh", suggestionPrefix("马sh", Lang.ZH))
        assertEquals(listOf("上", "马上"), continuationIndex.suggest("shang4", maxSuggestions = 7))
    }

    @Test fun multiSyllableToneConstraintsWorkWithOrWithoutSpaces() {
        assertTrue(index.suggest("nihao", maxSuggestions = 7).containsAll(listOf("你好", "尼好", "你号")))
        assertEquals(listOf("你好"), index.suggest("ni3hao3", maxSuggestions = 7))
        assertEquals(listOf("你好"), index.suggest("nǐ hǎo", maxSuggestions = 7))
        assertEquals(listOf("尼好"), index.suggest("ni2hao3", maxSuggestions = 7))
    }

    @Test fun uUmlautVAndColonAreEquivalentAndToneVariantsHaveOnlyFourOptions() {
        assertEquals(listOf("女"), index.suggest("nǚ", maxSuggestions = 7))
        assertEquals(listOf("女"), index.suggest("nv3", maxSuggestions = 7))
        assertEquals(listOf("女"), index.suggest("nu:3", maxSuggestions = 7))
        assertEquals(listOf("ǖ", "ǘ", "ǚ", "ǜ"), pinyinToneVariants("v"))
        assertEquals(listOf("ā", "á", "ǎ", "à"), pinyinToneVariants("a"))
        assertEquals(4, pinyinToneVariants("e").size)
    }

    @Test fun pinyinPrefixRetainsExplicitToneAndInternalSyllableSpaces() {
        assertEquals("ni3 hao3", chinesePinyinPrefix("你好 ni3 hao3"))
        assertEquals("ni3", chinesePinyinPrefix("ni3 "))
        assertEquals("ni3 ", chinesePinyinComposition("ni3 "))
        assertEquals("", chinesePinyinPrefix("你好 "))
    }

    @Test fun toneOptionsAndReplacementFollowStandardHanyuPinyinPlacement() {
        assertEquals(listOf("ā", "á", "ǎ", "à"), pinyinToneVariantsForInput("o", "xiao"))
        assertEquals(listOf("ē", "é", "ě", "è"), pinyinToneVariantsForInput("e", "xie"))
        assertEquals(listOf("ī", "í", "ǐ", "ì"), pinyinToneVariantsForInput("i", "gui"))
        assertEquals(listOf("ū", "ú", "ǔ", "ù"), pinyinToneVariantsForInput("u", "liu"))
        assertEquals(listOf("ō", "ó", "ǒ", "ò"), pinyinToneVariantsForInput("u", "you"))
        assertEquals(PinyinToneReplacement("mǎ", 2, 1), replacePinyinToneAtCursor("ma", 2, 2, "ǎ"))
        assertEquals(PinyinToneReplacement("mǎ hao", 2, 1), replacePinyinToneAtCursor("ma hao", 2, 2, "ǎ"))
        assertEquals(PinyinToneReplacement("xiǎo", 4, 2), replacePinyinToneAtCursor("xiao", 4, 4, "ǎ"))
        assertEquals(PinyinToneReplacement("nihǎo", 5, 3), replacePinyinToneAtCursor("nihao", 5, 5, "ǎ"))
        assertEquals(emptyList<String>(), pinyinToneVariantsForInput("o", "xiao "))
        assertEquals(null, replacePinyinToneAtCursor("ma", 1, 1, "ǎ"))
        assertEquals(null, replacePinyinToneAtCursor("ma", 2, 2, "ǘ"))
        assertEquals(null, replacePinyinToneAtCursor("ma", 1, 2, "ǎ"))
    }

    @Test fun tappingTheChineseToneKeyOpensFourOptionsAndSelectedToneFiltersHanzi() {
        assertTrue(isChinesePinyinTonePickerKey("zh", KeyAction.Text("ǎ")))
        assertFalse(isChinesePinyinTonePickerKey("zh", KeyAction.Text(".")))
        assertFalse(isChinesePinyinTonePickerKey("en", KeyAction.Text("ǎ")))
        assertFalse(isChinesePinyinTonePickerKey("zh", KeyAction.Text("a")))
        assertEquals(emptyList<String>(), pinyinToneVariantsAtCursor(""))
        assertEquals(emptyList<String>(), pinyinToneVariantsAtCursor("你好 "))
        assertEquals(listOf("ˉ", "ˊ", "ˇ", "ˋ"), pinyinTonePickerOptions(emptyList()))

        val options = pinyinToneVariantsAtCursor("ma")
        assertEquals(listOf("ā", "á", "ǎ", "à"), options)
        assertEquals(options, pinyinTonePickerOptions(options))
        val replacement = replacePinyinToneAtCursor("ma", 2, 2, options[2])!!
        assertEquals("mǎ", replacement.text)
        assertEquals(listOf("马", "马上"), index.suggest(replacement.text, maxSuggestions = 7))
    }

    @Test fun toneOptionsAndReplacementHandleDecomposedUnicodeMarks() {
        val decomposedAWithCaron = "ma\u030c"
        val decomposedUWithDiaeresis = "nu\u0308"
        assertEquals(listOf("ā", "á", "ǎ", "à"), pinyinToneVariantsForInput("a", decomposedAWithCaron))
        assertEquals(PinyinToneReplacement("mǎ", 2, 1), replacePinyinToneAtCursor(decomposedAWithCaron, 3, 3, "ǎ"))
        assertEquals(listOf("ǖ", "ǘ", "ǚ", "ǜ"), pinyinToneVariantsForInput("ü", decomposedUWithDiaeresis))
        assertEquals(PinyinToneReplacement("nǚ", 2, 1), replacePinyinToneAtCursor(decomposedUWithDiaeresis, 3, 3, "ǚ"))
    }

    @Test fun resultsAreCappedAtSevenAndHanOnly() {
        assertEquals(7, index.suggest("ma", maxSuggestions = 9).size)
        assertFalse(index.suggest("ma", maxSuggestions = 7).contains("混合A"))
    }
}
