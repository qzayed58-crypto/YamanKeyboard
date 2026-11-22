package com.yaman.keyboard.ime

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoogleSearchPanelViewInstrumentedTest {
    @Test
    fun stalledNavigationKeepsInputResponsiveAndExitsLoadingState() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null

        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "https://203.0.113.1/",
                    loadTimeoutMs = 1_500L,
                )
                panel = view
                activity.setContentView(view)

                // Input is handled on the UI thread while WebView's network request is pending.
                view.appendText("search input stays responsive")
                assertEquals("search input stays responsive", view.queryTextForTesting)
                assertTrue(view.isLoadingForTesting)
            }

            val testedPanel = checkNotNull(panel)
            val deadline = SystemClock.uptimeMillis() + 8_000L
            while (testedPanel.isLoadingForTesting && SystemClock.uptimeMillis() < deadline) {
                instrumentation.waitForIdleSync()
                SystemClock.sleep(50L)
            }
            instrumentation.waitForIdleSync()

            assertFalse(
                "WebView remained in its loading state beyond the watchdog window (error shown=${testedPanel.hasLoadFailedForTesting})",
                testedPanel.isLoadingForTesting,
            )
            assertEquals("search input stays responsive", testedPanel.queryTextForTesting)
        } finally {
            panel?.let { view -> scenario.onActivity { view.destroy() } }
            scenario.close()
        }
    }
}
