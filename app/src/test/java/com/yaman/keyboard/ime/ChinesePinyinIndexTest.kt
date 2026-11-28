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
            ChinesePinyinRecord("混合A", "ma1"),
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
