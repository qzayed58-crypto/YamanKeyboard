package com.yaman.keyboard.ime

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputPrivacyTest {
    @Test fun allPasswordEditorVariationsAreSensitive() {
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test fun ordinaryTextFieldsAreNotTreatedAsPasswords() {
        assertFalse(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL))
        assertFalse(isSensitiveInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_NORMAL))
    }

    @Test fun emailAndUriFieldsAreNotLearnedOrShared() {
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertTrue(isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
    }

    @Test fun localLearningAcceptsOnlyPlainWordTokens() {
        assertTrue(isPlainLearningText("hello world", Lang.EN))
        assertTrue(isPlainLearningText("مرحبا بالعالم", Lang.AR))
        assertTrue(isPlainLearningText("你好 世界", Lang.ZH))
        assertFalse(isPlainLearningText("hello@example.com", Lang.EN))
        assertFalse(isPlainLearningText("hello2", Lang.EN))
        assertFalse(isPlainLearningText("ni hao", Lang.ZH))
        assertFalse(isPlainLearningText("你好A", Lang.ZH))
        assertFalse(isPlainLearningText("مرحبا1", Lang.AR))
        assertFalse(isPlainLearningText("مرحبا!", Lang.AR))
        assertFalse(isPlainLearningText("مرحباabc", Lang.AR))
        assertFalse(isPlainLearningText("مرحبا😀", Lang.AR))
        // All Arabic letter forms and diacritics are plain learning text.
        assertTrue(isPlainLearningText("أكلت إلى آدم مؤمن سائل", Lang.AR))
        assertTrue(isPlainLearningText("كِتَابٌ", Lang.AR))
    }

    @Test fun completedArabicWordSurvivesDirectionalMarksAndKeepsDiacriticsDistinct() {
        val plain = "لآدم"
        val vocalized = "لآدَم"
        assertTrue(isPlainLearningText(plain, Lang.AR))
        assertTrue(isPlainLearningText(vocalized, Lang.AR))
        assertTrue(isLearnableSuggestionWord(plain, Lang.AR))
        assertTrue(isLearnableSuggestionWord(vocalized, Lang.AR))
        assertTrue(LearningPrivacyPolicy.sanitizeForLearning(plain) == plain)
        assertTrue(LearningPrivacyPolicy.sanitizeForLearning(vocalized) == vocalized)
        assertTrue(plain != vocalized)

        val completed = LearningPrivacyPolicy.completedWordAtCursor("تراب\u200F $plain\u200F")
        assertTrue(completed?.word == plain)
        assertTrue(completed?.contextBefore == "تراب ")
    }
}
