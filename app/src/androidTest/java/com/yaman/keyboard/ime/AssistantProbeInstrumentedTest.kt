package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Temporary: the structure of the real assistant pages. Removed before merging. */
@RunWith(AndroidJUnit4::class)
class AssistantProbeInstrumentedTest {
    @Test(timeout = 150_000L) fun gemini() = probe("gemini", SmartAssistant.GEMINI)

    @Test(timeout = 150_000L) fun chatgpt() = probe("chatgpt", SmartAssistant.CHATGPT)

    private fun findWeb(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findWeb(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun probe(name: String, assistant: SmartAssistant) {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var keyboard: KeyboardRootView? = null
        var found = ""
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                keyboard = root
                val frame = FrameLayout(activity)
                frame.addView(root, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
                activity.setContentView(frame)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "ar"),
                    layout = KeyboardLayouts.arabic,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.AR,
                    suggested = emptyList(),
                    clipItems = emptyList(),
                    recentItems = emptyList(),
                    quranHistoryItems = emptyList(),
                    draft = "",
                    selectionStart = 0,
                    selectionEnd = 0,
                    translateStatus = "",
                    listening = false,
                    listeningTarget = "host",
                )
                root.setGoogleSearchMode(true, assistant)
                root.setPanel("google")
                root.setGoogleSearchQuery("ما هي عاصمة اليمن؟")
                root.submitGoogleSearch()
            }
            Thread.sleep(32_000L)
            found += " SHOT ${name}1 " + picture(scenario, keyboard!!) + " ENDSHOT"
            val latch = CountDownLatch(1)
            scenario.onActivity {
                findWeb(keyboard!!)!!.evaluateJavascript(SCRIPT) { found += " LAYOUT $name $it ENDLAYOUT"; latch.countDown() }
            }
            latch.await(20, TimeUnit.SECONDS)
            scenario.onActivity {
                keyboard!!.setGoogleSearchQuery("وكم عدد سكانها؟")
                keyboard!!.submitGoogleSearch()
            }
            Thread.sleep(28_000L)
            found += " SHOT ${name}2 " + picture(scenario, keyboard!!) + " ENDSHOT"
        } finally {
            runCatching { scenario.close() }
        }
        fail(found)
    }

    private fun picture(
        scenario: ActivityScenario<GoogleSearchTestHostActivity>,
        root: KeyboardRootView,
    ): String {
        val screen: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        var encoded = ""
        scenario.onActivity {
            val at = IntArray(2)
            root.getLocationOnScreen(at)
            val top = at[1].coerceIn(0, screen.height - 1)
            val cut = Bitmap.createBitmap(screen, 0, top, screen.width, root.height.coerceIn(1, screen.height - top))
            val small = Bitmap.createScaledBitmap(cut, 300, 300 * cut.height / cut.width, true)
            val bytes = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 55, bytes)
            encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        }
        return encoded
    }

    private val SCRIPT = """
(function () {
  var talk = document.querySelector('[data-test-id="chat-history-container"], [aria-label="Conversation"], user-query, [data-message-author-role="user"], [data-user-message-bubble]');
  var out = ['URL ' + location.pathname + ' H ' + innerHeight + ' doc ' + document.documentElement.scrollHeight + ' styled ' + (window.__yamanStyled || []).length];
  (window.__yamanStyled || []).forEach(function (p) { out.push('set ' + p[0].tagName + '.' + String(p[0].className).slice(0, 30) + ' ' + p[1]); });
  for (var el = talk; el && el !== document.documentElement; el = el.parentElement) {
    var r = el.getBoundingClientRect(), s = getComputedStyle(el);
    out.push(el.tagName.toLowerCase() + '.' + String(el.className).split(' ')[0] + ' ' + Math.round(r.top) + '+' + Math.round(r.height) +
      ' mt ' + s.marginTop + ' pt ' + s.paddingTop + ' pb ' + s.paddingBottom + ' h ' + s.height + ' top ' + s.top);
  }
  return out.join('\n');
})()
""".trim()
}
