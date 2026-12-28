package com.yaman.keyboard.ime

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Temporary: the structure of the real assistant pages. Removed before merging. */
@RunWith(AndroidJUnit4::class)
class AssistantProbeInstrumentedTest {
    @Test(timeout = 100_000L) fun gemini() = probe("gemini", SmartAssistant.GEMINI)

    @Test(timeout = 100_000L) fun chatgpt() = probe("chatgpt", SmartAssistant.CHATGPT)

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
            val latch = CountDownLatch(1)
            scenario.onActivity {
                findWeb(keyboard!!)!!.evaluateJavascript(SCRIPT) { found = it.orEmpty(); latch.countDown() }
            }
            latch.await(20, TimeUnit.SECONDS)
        } finally {
            runCatching { scenario.close() }
        }
        fail("DOM $name $found ENDDOM")
    }

    private val SCRIPT = """
(function () {
  var question = 'ما هي عاصمة اليمن؟';
  var text = function (e) { return (e.innerText || '').replace(/\s+/g, ' ').trim(); };
  var d = function (el) {
    var r = el.getBoundingClientRect(), s = getComputedStyle(el), a = '';
    ['data-test-id','data-testid','role','aria-label','name','data-message-author-role','data-turn'].forEach(function (n) {
      if (el.hasAttribute(n)) a += '[' + n + '=' + el.getAttribute(n).slice(0, 30) + ']';
    });
    var c = typeof el.className === 'string' ? el.className.split(/\s+/).filter(Boolean).slice(0, 4).join('.') : '';
    return el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + (c ? '.' + c : '') + a +
      '{' + s.position + ' ' + Math.round(r.top) + '+' + Math.round(r.height) + ' n' + el.children.length +
      (s.overflowY === 'auto' || s.overflowY === 'scroll' ? ' scroll' : '') + '}';
  };
  var chain = function (el) { var s = []; while (el && el !== document.documentElement) { s.push(d(el)); el = el.parentElement; } return s.join(' < '); };
  var leaves = function (test) {
    var m = [].filter.call(document.querySelectorAll('body *'), function (e) {
      return !/^(SCRIPT|STYLE|NOSCRIPT)${'$'}/.test(e.tagName) && e.getClientRects().length > 0 && test(text(e), e);
    });
    return m.filter(function (e) { return !m.some(function (o) { return o !== e && e.contains(o); }); });
  };
  var out = ['URL ' + location.pathname, 'H ' + innerHeight + ' W ' + innerWidth];
  var add = function (label, list) { list.slice(0, 3).forEach(function (e) { out.push(label + ': ' + chain(e)); }); };
  add('box', leaves(function (t, e) { return e.matches('textarea,[contenteditable="true"]'); }));
  add('signin', leaves(function (t) { return /^(Sign in|Log in|Get app)|تسجيل الدخول/.test(t); }));
  add('mistakes', leaves(function (t) { return /can make mistakes|يخطئ|أخطاء/.test(t); }));
  add('asked', leaves(function (t) { return t === question; }));
  add('answer', leaves(function (t, e) { return t.indexOf('صنعاء') >= 0 && !e.matches('textarea,[contenteditable="true"]'); }));
  add('fixed', [].filter.call(document.querySelectorAll('body *'), function (e) {
    var p = getComputedStyle(e).position; return (p === 'fixed' || p === 'sticky') && e.getClientRects().length > 0;
  }));
  return out.join('\n');
})()
""".trim()
}
