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

    @Test(timeout = 150_000L) fun geminiAgain() = probe("geminiagain", SmartAssistant.GEMINI)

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
                findWeb(keyboard!!)?.evaluateJavascript(SCRIPT) { found += " LAYOUT $name $it ENDLAYOUT"; latch.countDown() }
                    ?: run { found += " NOWEB attached=${keyboard!!.isAttachedToWindow} same=${keyboard!!.context === it}"; latch.countDown() }
            }
            latch.await(20, TimeUnit.SECONDS)
            scenario.onActivity {
                keyboard!!.setGoogleSearchQuery("وكم عدد سكانها؟")
                keyboard!!.submitGoogleSearch()
            }
            Thread.sleep(28_000L)
            found += " SHOT ${name}2 " + picture(scenario, keyboard!!) + " ENDSHOT"
            val again = CountDownLatch(1)
            scenario.onActivity {
                findWeb(keyboard!!)?.evaluateJavascript(SCRIPT) { found += " LAYOUT ${name} $it ENDLAYOUT"; again.countDown() }
                    ?: again.countDown()
            }
            again.await(20, TimeUnit.SECONDS)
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
  var text = function (e) { return (e.innerText || '').replace(/\s+/g, ' ').trim(); };
  var d = function (el) {
    var r = el.getBoundingClientRect(), s = getComputedStyle(el);
    var c = typeof el.className === 'string' ? el.className.split(/\s+/).filter(Boolean).slice(0, 3).join('.') : '';
    return el.tagName.toLowerCase() + (c ? '.' + c : '') + '{' + s.position + ' ' + Math.round(r.top) + '+' + Math.round(r.height) + '}';
  };
  var chain = function (el) { var o = []; while (el && el !== document.body) { o.push(d(el)); el = el.parentElement; } return o.join(' < '); };
  var out = ['URL ' + location.pathname + ' styled ' + (window.__yamanStyled || []).length];
  var m = [].filter.call(document.querySelectorAll('body *'), function (e) {
    return e.getClientRects().length > 0 && /Try app|Open app|Google Play/.test(text(e));
  });
  m.filter(function (e) { return !m.some(function (o) { return o !== e && e.contains(o); }); }).slice(0, 2)
    .forEach(function (e) { out.push('banner ' + chain(e)); });
  [].forEach.call(document.querySelectorAll('user-query'), function (q) { out.push('asked ' + Math.round(q.getBoundingClientRect().top) + ' ' + text(q).slice(0, 40)); });
  [].forEach.call(document.querySelectorAll('model-response'), function (a) { out.push('answer ' + Math.round(a.getBoundingClientRect().top) + ' ' + text(a).slice(0, 80)); });
  var sc = document.querySelector('infinite-scroller');
  if (sc) out.push('scroll ' + Math.round(sc.scrollTop) + ' of ' + sc.scrollHeight + ' view ' + sc.clientHeight);
  return out.join('\n');
})()
""".trim()
}
