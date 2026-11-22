package com.yaman.keyboard.ime

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class GoogleSearchPanelViewInstrumentedTest {
    @Test(timeout = 30_000L)
    fun focusingSearchInputRequestsKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val keyboardRequested = CountDownLatch(1)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    onSearchInputActivated = { keyboardRequested.countDown() },
                )
                panel = view
                activity.setContentView(view)
                view.queryInputForTesting.requestFocus()
            }
            assertTrue("Focusing the search field should request the keyboard", keyboardRequested.await(2, TimeUnit.SECONDS))
            assertTrue(checkNotNull(panel).queryInputForTesting.hasFocus())
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun submittingQueryOpensChromeUrlAndLeavesSearchFieldVisible() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val openedUrl = AtomicReference<String>()
        val submitted = CountDownLatch(1)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "https://example.com/search?q={query}",
                    onSearchSubmitted = { submitted.countDown() },
                    onOpenInChrome = openedUrl::set,
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("hello world")
                view.submitSearch()
            }
            assertTrue("Submitting the search should hide the key grid", submitted.await(2, TimeUnit.SECONDS))
            assertEquals("https://example.com/search?q=hello+world", openedUrl.get())
            val activePanel = checkNotNull(panel)
            assertEquals("hello world", activePanel.queryTextForTesting)
            assertTrue("The search field should remain visible", activePanel.queryInputForTesting.isShown)
            assertTrue("The search field should stay attached to the launcher panel", activePanel.queryInputForTesting.parent != null)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun blankSubmissionOpensConfiguredHomePage() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val openedUrl = AtomicReference<String>()
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "https://gemini.google.com/",
                    onOpenInChrome = openedUrl::set,
                )
                panel = view
                activity.setContentView(view)
                view.submitSearch()
            }
            assertEquals("https://gemini.google.com/", openedUrl.get())
            assertEquals("", checkNotNull(panel).queryTextForTesting)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }
}
