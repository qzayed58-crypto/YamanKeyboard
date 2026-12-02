package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommaSpacingPolicyTest {
    @Test fun appendsSpaceAfterThePrimaryCommaInEveryKeyboardLanguage() {
        Lang.values().forEach { language ->
            val comma = if (language == Lang.AR) "،" else ","
            assertTrue(
                "$language should append a space after its primary comma",
                CommaSpacingPolicy.shouldInsertTrailingSpace(comma, null),
            )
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
