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
}
