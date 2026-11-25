package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardViewLabelSizingTest {
    @Test fun longSearchLabelShrinksToTheAvailableKeyWidth() {
        assertEquals(11f, fittedKeyboardLabelTextSize(baseSize = 22f, measuredWidth = 88f, availableWidth = 44f), 0.001f)
    }

    @Test fun labelThatAlreadyFitsKeepsItsPreferredSize() {
        assertEquals(16f, fittedKeyboardLabelTextSize(baseSize = 16f, measuredWidth = 40f, availableWidth = 52f), 0.001f)
    }
}
