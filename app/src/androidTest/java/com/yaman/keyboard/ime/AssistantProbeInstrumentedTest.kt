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
    @Test(timeout = 200_000L) fun gemini() = probe(SmartAssistant.GEMINI)

    @Test(timeout = 200_000L) fun chatgpt() = probe(SmartAssistant.CHATGPT)

    private fun probe(assistant: SmartAssistant) {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        val report = StringBuilder("PROBE ${assistant.id}")
        fun ask(question: String) {
            scenario.onActivity {
                panel!!.setQuery(question)
                panel!!.submitSearch()
            }
        }
        fun look(tag: String, question: String) {
            val latch = CountDownLatch(1)
            scenario.onActivity {
                val view = panel!!
                val js = """(function(q){var all=function(s){return Array.prototype.slice.call(document.querySelectorAll(s))};
                    var vis=function(e){return e.getClientRects().length>0};
                    return [location.pathname.slice(0,30),
                    'turns='+all('[data-message-author-role="user"]').length,
                    'echo='+all('div,p,span,h4,h5,h6').filter(function(n){return n.children.length===0&&n.textContent.trim()===q}).map(function(n){var s='',e=n;for(var i=0;i<4&&e;i++){s+=e.tagName+'['+Array.prototype.map.call(e.attributes,function(a){return a.name+'='+a.value.slice(0,24)}).join(' ')+']<';e=e.parentElement}return s}).join('|'),
                    'boxes='+all('[contenteditable=true],textarea').map(function(e){return e.tagName+'#'+e.id+' name='+e.getAttribute('name')+' testid='+(e.getAttribute('data-testid')||e.getAttribute('data-test-id'))+' label='+e.getAttribute('aria-label')+' shown='+vis(e)+' text='+(e.value||e.innerText||'').slice(0,30)}).join(';'),
                    'buttons='+all('button').filter(vis).map(function(b){return (b.getAttribute('data-testid')||b.getAttribute('data-test-id')||'')+':'+(b.getAttribute('aria-label')||'')}).join(','),
                    'body='+document.body.innerText.replace(/\s+/g,' ').slice(0,250)].join(' ## ')})(${SmartAssistantScript.jsString(question)})"""
                view.webViewForTesting.evaluateJavascript(js) { value ->
                    report.append(" @@@ $tag note=[${view.infoNoteForTesting.text}] query=[${view.queryTextForTesting}] page=$value")
                    latch.countDown()
                }
            }
            latch.await(10, TimeUnit.SECONDS)
        }
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(activity, onReturnToKeyboard = {}, assistant = assistant)
                panel = view
                activity.setContentView(view)
            }
            val first = "ما هي عاصمة اليمن؟"
            ask(first)
            Thread.sleep(14_000L); look("first14s", first)
            Thread.sleep(14_000L); look("first28s", first)
            val second = "وما عاصمة عمان؟"
            ask(second)
            Thread.sleep(16_000L); look("second16s", second)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
        fail(report.toString().replace('\n', ' '))
    }
}
