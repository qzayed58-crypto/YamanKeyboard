package com.yaman.keyboard.ime

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Temporary: reports what the real assistant sites do inside the panel. Removed before merging. */
@RunWith(AndroidJUnit4::class)
class AssistantProbeInstrumentedTest {
    @Test(timeout = 150_000L) fun gemini() = probe(SmartAssistant.GEMINI)

    @Test(timeout = 150_000L) fun chatgpt() = probe(SmartAssistant.CHATGPT)

    private fun probe(assistant: SmartAssistant) {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        val report = StringBuilder()
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(activity, onReturnToKeyboard = {}, assistant = assistant)
                panel = view
                activity.setContentView(view)
                view.setQuery("What is the capital of Yemen?")
                view.submitSearch()
            }
            for (round in 1..4) {
                Thread.sleep(if (round == 1) 15_000L else 12_000L)
                val latch = CountDownLatch(1)
                scenario.onActivity {
                    val view = panel!!
                    val note = view.infoNoteForTesting.text
                    val box = view.queryTextForTesting
                    view.webViewForTesting.evaluateJavascript(
                        "location.href.slice(0,140) + ' || ' + document.title + ' || boxes=' + " +
                            "document.querySelectorAll('[contenteditable=true],textarea').length + ' || ' + " +
                            "(document.body ? document.body.innerText.replace(/\\s+/g,' ').slice(0,500) : '')",
                    ) { value ->
                        report.append("\nPROBE ${assistant.id} round=$round note=[$note] query=[$box] page=$value")
                        latch.countDown()
                    }
                }
                latch.await(10, TimeUnit.SECONDS)
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
        fail(report.toString())
    }
}
