package com.yaman.keyboard.ime

import android.text.InputType

/** Fast, bounded retries for an actual host editor that has not shown the IME yet. */
internal object ImeKeyboardShowPolicy {
    const val RETRY_WINDOW_MS = 250L
    val retryDelaysMs: List<Long> = listOf(75L, 150L, 225L)

    fun isTextEntryInputType(inputType: Int): Boolean = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT,
        InputType.TYPE_CLASS_NUMBER,
        InputType.TYPE_CLASS_PHONE,
        InputType.TYPE_CLASS_DATETIME -> true
        else -> false
    }
}
