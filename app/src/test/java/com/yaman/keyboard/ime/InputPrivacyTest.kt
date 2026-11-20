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
        assertFalse(isPlainLearningText("hello@example.com", Lang.EN))
        assertFalse(isPlainLearningText("hello2", Lang.EN))
        assertFalse(isPlainLearningText("مرحبا1", Lang.AR))
        assertFalse(isPlainLearningText("مرحبا!", Lang.AR))
    }
}
