package com.yaman.keyboard.ime

import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnterButtonPolicyTest {
    @Test fun translationUsesArabicDoneForArabicSource() {
        val sourceLanguage = EnterButtonPolicy.translationSourceLanguage("السلام عليكم", Lang.EN)
        assertEquals("تم", EnterButtonPolicy.label(true, sourceLanguage, EditorInfo.IME_ACTION_DONE))
    }

    @Test fun translationUsesEnglishDoneForEnglishSource() {
        val sourceLanguage = EnterButtonPolicy.translationSourceLanguage("Hello there", Lang.AR)
        assertEquals("Done", EnterButtonPolicy.label(true, sourceLanguage, EditorInfo.IME_ACTION_DONE))
    }

    @Test fun emptyTranslationUsesTheSelectedKeyboardLanguageAsTheFallback() {
        assertEquals(Lang.AR, EnterButtonPolicy.translationSourceLanguage("", Lang.AR))
        assertEquals(Lang.EN, EnterButtonPolicy.translationSourceLanguage("", Lang.EN))
    }

    @Test fun ordinaryTypingShowsNewlineInsteadOfDone() {
        assertEquals("⏎", EnterButtonPolicy.label(false, Lang.EN, EditorInfo.IME_ACTION_DONE))
        assertFalse(EnterButtonPolicy.shouldPerformEditorAction(false, EditorInfo.IME_ACTION_DONE, false, false))
    }

    @Test fun translationDoneDoesNotDispatchHostEditorAction() {
        assertFalse(EnterButtonPolicy.shouldPerformEditorAction(true, EditorInfo.IME_ACTION_DONE, false, false))
    }

    @Test fun otherHostActionsAndMultilineBehaviorRemainUnchanged() {
        assertEquals("Send", EnterButtonPolicy.label(false, Lang.EN, EditorInfo.IME_ACTION_SEND))
        assertTrue(EnterButtonPolicy.shouldPerformEditorAction(false, EditorInfo.IME_ACTION_SEND, false, false))
        assertFalse(EnterButtonPolicy.shouldPerformEditorAction(false, EditorInfo.IME_ACTION_SEND, false, true))
    }
}
