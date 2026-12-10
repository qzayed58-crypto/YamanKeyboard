package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommaSpacingPolicyTest {
    @Test fun appendsSpaceAfterThePrimaryCommaInEveryKeyboardLanguage() {
        Lang.values().forEach { language ->
            val comma = if (language == Lang.AR) "،" else ","
            val insertsSpace = CommaSpacingPolicy.shouldInsertTrailingSpace(comma, null, language)
            assertTrue("$language should append a space after its primary comma", insertsSpace)
        }
    }

    @Test fun recognizesArabicChineseAndJapaneseCommaVariants() {
        listOf(",", "،", "，", "、").forEach { comma ->
            assertTrue(
                "$comma should receive a trailing space",
                CommaSpacingPolicy.shouldInsertTrailingSpace(comma, "next"),
            )
        }
    }

    @Test fun japaneseBottomRowCommaAndJapaneseCommaAddOneSpaceWithoutChangingPunctuation() {
        assertTrue(CommaSpacingPolicy.shouldInsertTrailingSpace(",", null, Lang.JA))
        assertTrue(CommaSpacingPolicy.shouldInsertTrailingSpace("、", null, Lang.JA))
        assertFalse(CommaSpacingPolicy.shouldInsertTrailingSpace("、", " next", Lang.JA))
        assertFalse(CommaSpacingPolicy.shouldInsertTrailingSpace("，", null, Lang.JA))
    }

    @Test fun doesNotDuplicateSpaceWhenWhitespaceAlreadyFollows() {
        listOf(" ", "\t", "\n", "\r\n").forEach { existingWhitespace ->
            assertFalse(
                "Should preserve existing following whitespace: ${existingWhitespace.replace("\n", "\\n")}",
                CommaSpacingPolicy.shouldInsertTrailingSpace(",", existingWhitespace),
            )
        }
    }

    @Test fun doesNotAppendSpaceAfterOtherMarksOrMultiCharacterText() {
        listOf(".", "!", "?", ";", "::", ",,").forEach { text ->
            assertFalse(
                "$text is not one comma character",
                CommaSpacingPolicy.shouldInsertTrailingSpace(text, "word"),
            )
        }
    }
}
