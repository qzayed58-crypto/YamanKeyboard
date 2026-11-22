package com.yaman.keyboard.ime

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class GoogleSearchPanelViewInstrumentedTest {
    @Test(timeout = 30_000L)
    fun stalledNavigationKeepsInputResponsiveAndExitsLoadingState() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val requestAccepted = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        Thread({
            try {
                server.accept().use {
                    requestAccepted.countDown()
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            } catch (_: Exception) {
                // The test's bounded assertions report whether the request reached the fixture.
            }
        }, "google-search-stalled-test-server").apply {
            isDaemon = true
            start()
        }

        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            val setup = FutureTask<Unit> {
                scenario.onActivity { activity ->
                    val view = GoogleSearchPanelView(
                        context = activity,
                        onReturnToKeyboard = {},
                        initialUrl = "http://127.0.0.1:${server.localPort}/stalled",
                        loadTimeoutMs = 8_000L,
                    )
                    panel = view
                    activity.setContentView(view)
                }
            }
            Thread(setup, "google-search-test-setup").apply { isDaemon = true; start() }
            setup.get(5, TimeUnit.SECONDS)

            assertTrue(
                "WebView did not connect to the intentionally stalled local endpoint",
                requestAccepted.await(3, TimeUnit.SECONDS),
            )
            val testedPanel = checkNotNull(panel)
            assertTrue("The request should still be pending before the input event", testedPanel.isLoadingForTesting)
            assertFalse("The request should not have failed before the watchdog", testedPanel.hasLoadFailedForTesting)

            // Run a second UI callback after the request is known to be stalled; it must return promptly.
            val inputUpdate = FutureTask<Unit> {
                scenario.onActivity { testedPanel.appendText("still responsive") }
            }
            Thread(inputUpdate, "google-search-test-input").apply { isDaemon = true; start() }
            inputUpdate.get(2, TimeUnit.SECONDS)
            assertEquals("still responsive", testedPanel.queryTextForTesting)
            assertTrue("Input handling should return while the network request is still pending", testedPanel.isLoadingForTesting)
            assertFalse("The network request should still be pending after input handling", testedPanel.hasLoadFailedForTesting)

            val deadline = SystemClock.uptimeMillis() + 10_000L
            while (testedPanel.isLoadingForTesting && SystemClock.uptimeMillis() < deadline) {
                Thread.sleep(25L)
            }

            assertFalse(
                "WebView remained in its loading state beyond the watchdog window (error shown=${testedPanel.hasLoadFailedForTesting})",
                testedPanel.isLoadingForTesting,
            )
            assertTrue("A stalled navigation should leave the panel in its recoverable error state", testedPanel.hasLoadFailedForTesting)
            assertTrue("The timeout watchdog, not only a navigation error, should stop the stalled request", testedPanel.didLoadTimeoutFireForTesting)
            assertEquals("still responsive", testedPanel.queryTextForTesting)
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            panel?.let { view ->
                val cleanup = FutureTask<Unit> { scenario.onActivity { view.destroy() } }
                Thread(cleanup, "google-search-test-cleanup").apply { isDaemon = true; start() }
                runCatching { cleanup.get(1, TimeUnit.SECONDS) }
            }
            runCatching { scenario.close() }
        }
    }
}
