package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSuggestionStateTest {
    @Test
    fun copiedWhileHiddenAppearsOnNextKeyboardOnly() {
        val state = ClipboardSuggestionState()

        state.onClipboardCopied("copied text", keyboardVisible = false)

        assertEquals("copied text", state.onKeyboardAppeared())
        state.onKeyboardDismissed()
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun copiedWhileKeyboardIsVisibleAppearsImmediatelyAndIsNotReplayed() {
        val state = ClipboardSuggestionState()

        state.onKeyboardAppeared()
        state.onClipboardCopied("copied text", keyboardVisible = true)

        assertEquals("copied text", state.visibleText)
        state.onKeyboardDismissed()
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun sensitiveKeyboardAppearanceDiscardsPendingSuggestion() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("private text", keyboardVisible = false)

        assertNull(state.onKeyboardAppeared(allowSuggestion = false))
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun unavailableClipDiscardsPendingAndVisibleSuggestions() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("old pending", keyboardVisible = false)
        state.onClipboardUnavailable()
        assertNull(state.onKeyboardAppeared())

        state.onClipboardCopied("old visible", keyboardVisible = true)
        state.onClipboardUnavailable()
        assertNull(state.visibleText)
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun blankClipDoesNotLeaveAnOldSuggestion() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("old pending", keyboardVisible = false)
        state.onClipboardCopied(" ", keyboardVisible = false)
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun pastingConsumesSuggestion() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("copied text", keyboardVisible = false)
        state.onKeyboardAppeared()

        state.onPasted()

        assertNull(state.visibleText)
        assertNull(state.onKeyboardAppeared())
    }

    @Test
    fun typedAndSentTextConsumesSuggestion() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("copied text", keyboardVisible = false)
        state.onKeyboardAppeared()

        state.onTypedInput()

        assertTrue(state.onSent())
        assertNull(state.visibleText)
    }

    @Test
    fun sendWithoutTypingKeepsSuggestionAndHostClearConsumesTypedSuggestion() {
        val state = ClipboardSuggestionState()
        state.onClipboardCopied("copied text", keyboardVisible = false)
        state.onKeyboardAppeared()

        assertFalse(state.onSent())
        assertEquals("copied text", state.visibleText)
        state.onTypedInput()
        assertFalse(state.onHostInputCleared(inputIsEmpty = false))
        assertTrue(state.onHostInputCleared(inputIsEmpty = true))
        assertNull(state.visibleText)
    }
}
