package com.yaman.keyboard.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAnswerDirectionPolicyTest {
    @Test fun usesTheFirstArabicOrLatinLetterAndFallsBackForEmptyText() {
        assertTrue(AiAnswerDirectionPolicy.isArabic("\u200f١. الإجابة هنا", fallback = false))
        assertFalse(AiAnswerDirectionPolicy.isArabic("  1. The answer is here", fallback = true))
        assertTrue(AiAnswerDirectionPolicy.isArabic("   ", fallback = true))
        assertFalse(AiAnswerDirectionPolicy.isArabic("   ", fallback = false))
    }
}
