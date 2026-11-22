package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GoogleSearchSessionTest {
    @Before fun resetSession() {
        GoogleSearchSession.end()
    }

    @Test fun beginningSearchActivatesTheInKeyboardSession() {
        GoogleSearchSession.begin()

        assertTrue(GoogleSearchSession.active)
    }

    @Test fun endingSearchClosesTheInKeyboardSession() {
        GoogleSearchSession.begin()
        GoogleSearchSession.end()

        assertFalse(GoogleSearchSession.active)
    }
}
