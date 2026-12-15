package com.yaman.keyboard.ime

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeKeyboardShowPolicyTest {
    @Test
    fun onlyActualEditorInputTypesAreEligible() {
        assertTrue(ImeKeyboardShowPolicy.isTextEntryInputType(InputType.TYPE_CLASS_TEXT))
        assertTrue(
            ImeKeyboardShowPolicy.isTextEntryInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            ),
        )
        assertTrue(ImeKeyboardShowPolicy.isTextEntryInputType(InputType.TYPE_CLASS_NUMBER))
        assertTrue(ImeKeyboardShowPolicy.isTextEntryInputType(InputType.TYPE_CLASS_PHONE))
        assertTrue(ImeKeyboardShowPolicy.isTextEntryInputType(InputType.TYPE_CLASS_DATETIME))
        assertFalse(ImeKeyboardShowPolicy.isTextEntryInputType(InputType.TYPE_NULL))
        assertFalse(ImeKeyboardShowPolicy.isTextEntryInputType(0))
    }

    @Test
    fun retryRequestsAreSpacedCloselyAndStopWithinThe250MillisecondWindow() {
        assertEquals(listOf(75L, 150L, 225L), ImeKeyboardShowPolicy.retryDelaysMs)
        assertTrue(ImeKeyboardShowPolicy.retryDelaysMs.all { it in 1L..ImeKeyboardShowPolicy.RETRY_WINDOW_MS })
        assertTrue(ImeKeyboardShowPolicy.retryDelaysMs.last() <= ImeKeyboardShowPolicy.RETRY_WINDOW_MS)
    }

    @Test
    fun hideSuppressesRestartCallbacksUntilGenuineTapOrDifferentEditor() {
        val guard = EditorShowGuard()
        // First focus may request show.
        assertTrue(guard.shouldRequestShow("app|1|field|1", genuineUserTap = false))
        guard.onWindowShown()
        // User hides with Back while the editor stays focused: host restart
        // and tool-type callbacks for the same editor must not re-show.
        guard.onWindowHidden("app|1|field|1")
        assertFalse(guard.shouldRequestShow("app|1|field|1", genuineUserTap = false))
        assertTrue(guard.isSuppressed("app|1|field|1"))
        // A different editor is a fresh start.
        assertTrue(guard.shouldRequestShow("app|2|other|1", genuineUserTap = false))
        // A genuine tap on the same editor overrides the hide and clears it.
        assertTrue(guard.shouldRequestShow("app|1|field|1", genuineUserTap = true))
        assertFalse(guard.isSuppressed("app|1|field|1"))
        assertTrue(guard.shouldRequestShow("app|1|field|1", genuineUserTap = false))
    }

    @Test
    fun finishInputClearsHideSuppression() {
        val guard = EditorShowGuard()
        guard.onWindowHidden("app|1|field|1")
        guard.onFinishInput()
        assertTrue(guard.shouldRequestShow("app|1|field|1", genuineUserTap = false))
    }
}
