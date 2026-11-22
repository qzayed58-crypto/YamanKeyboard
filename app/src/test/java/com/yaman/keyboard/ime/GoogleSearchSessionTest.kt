package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GoogleSearchSessionTest {
    @Before fun resetSession() {
        GoogleSearchSession.end()
    }

    @Test fun externalBrowserRoundTripKeepsSearchSessionActive() {
        GoogleSearchSession.begin()
        GoogleSearchSession.markExternalBrowserPending()

        assertTrue(GoogleSearchSession.active)
        assertTrue(GoogleSearchSession.externalBrowserPending)

        GoogleSearchSession.resumedFromExternalBrowser()

        assertTrue(GoogleSearchSession.active)
        assertFalse(GoogleSearchSession.externalBrowserPending)
    }

    @Test fun onlyTheActiveExternalChromeSessionIsMarkedAsBrowserInput() {
        GoogleSearchSession.begin()
        GoogleSearchSession.markExternalBrowserPending()

        assertTrue(GoogleSearchSession.isExternalChromeInput("com.android.chrome"))
        assertFalse(GoogleSearchSession.isExternalChromeInput("com.example.editor"))

        GoogleSearchSession.resumedFromExternalBrowser()
        assertFalse(GoogleSearchSession.isExternalChromeInput("com.android.chrome"))
    }

    @Test fun endingSearchClearsPendingExternalBrowserState() {
        GoogleSearchSession.begin()
        GoogleSearchSession.markExternalBrowserPending()
        GoogleSearchSession.end()

        assertFalse(GoogleSearchSession.active)
        assertFalse(GoogleSearchSession.externalBrowserPending)
    }

    @Test fun externalBrowserPendingIsIgnoredBeforeSearchBegins() {
        GoogleSearchSession.markExternalBrowserPending()

        assertFalse(GoogleSearchSession.active)
        assertFalse(GoogleSearchSession.externalBrowserPending)
    }
}
