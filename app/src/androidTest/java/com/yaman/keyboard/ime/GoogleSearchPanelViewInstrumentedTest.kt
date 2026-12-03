package com.yaman.keyboard.ime

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class GoogleSearchPanelViewInstrumentedTest {
    @Test(timeout = 30_000L)
    fun searchButtonsAndDescriptionsRefreshWhenAppLanguageChanges() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val prefs = activity.getSharedPreferences(KeyboardPreferences.FILE, android.content.Context.MODE_PRIVATE)
                val previousLanguage = prefs.getString("app_language", null)
                try {
                    prefs.edit().putString("app_language", "ar").commit()
                    val view = GoogleSearchPanelView(activity, onReturnToKeyboard = {}, initialUrl = "http://localhost:8080/")
                    panel = view
                    activity.setContentView(view)
                    assertEquals("بحث", view.searchButtonForTesting.text.toString())
                    assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, view.topBarForTesting.layoutDirection)
                    assertEquals("لصق", view.resultsInsertButtonForTesting.text.toString())
                    assertEquals("لصق النص المحدد في حقل الكتابة", view.resultsInsertButtonForTesting.contentDescription.toString())

                    prefs.edit().putString("app_language", "en").commit()
                    view.refreshLanguage()
                    val searchButton = view.searchButtonForTesting
                    assertEquals("Search", searchButton.text.toString())
                    assertEquals(android.view.Gravity.CENTER, searchButton.gravity)
                    val availableTextWidth = searchButton.layoutParams.width - searchButton.paddingLeft - searchButton.paddingRight
                    assertTrue("The Search label must fit inside its button", searchButton.paint.measureText("Search") <= availableTextWidth)
                    assertEquals("Return to the regular keyboard", view.returnButtonForTesting.contentDescription.toString())
                    assertEquals("Voice input for search", view.voiceSearchButtonForTesting.contentDescription.toString())
                    assertEquals("Paste", view.resultsInsertButtonForTesting.text.toString())
                    assertEquals("Paste selected page text at the host cursor", view.resultsInsertButtonForTesting.contentDescription.toString())
                } finally {
                    val edit = prefs.edit()
                    if (previousLanguage == null) edit.remove("app_language") else edit.putString("app_language", previousLanguage)
                    edit.commit()
                }
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun choosingSearchSuggestionReplacesOnlyTheCurrentWord() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(activity, onReturnToKeyboard = {}, initialUrl = "http://localhost:8080/")
                panel = view
                activity.setContentView(view)
                view.setQuery("search for c tomorrow")
                view.queryInputForTesting.setSelection("search for c".length)
                view.replaceCurrentWordWithSuggestion("coffee")
                assertEquals("search for coffee tomorrow", view.queryTextForTesting)
                assertEquals("search for coffee ".length, view.queryInputForTesting.selectionStart)
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun typingAndDeletingInSearchPublishesTheCurrentQueryAndCaret() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        val queryChanges = mutableListOf<Triple<String, Int, Int>>()
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/",
                    onQueryChanged = { query, start, end -> queryChanges += Triple(query, start, end) },
                )
                panel = view
                activity.setContentView(view)
                view.appendText("ca")
                view.deleteBackward()
                view.appendText("o")
            }
            assertEquals(
                listOf(
                    Triple("ca", 2, 2),
                    Triple("c", 1, 1),
                    Triple("co", 2, 2),
                ),
                queryChanges,
            )
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun selectingSearchSuggestionReplacesOnlySelectedTextAndAddsNoDuplicateSpace() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(activity, onReturnToKeyboard = {}, initialUrl = "http://localhost:8080/")
                panel = view
                activity.setContentView(view)
                view.setQuery("one two three")
                view.queryInputForTesting.setSelection(4, 7)
                view.replaceCurrentWordWithSuggestion("second")
                assertEquals("one second three", view.queryTextForTesting)
                assertEquals("one second ".length, view.queryInputForTesting.selectionStart)
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun focusingSearchInputKeepsTheEmbeddedKeyboardAvailable() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/",
                )
                panel = view
                activity.setContentView(view)
                view.queryInputForTesting.requestFocus()
            }
            val activePanel = checkNotNull(panel)
            assertTrue(activePanel.queryInputForTesting.hasFocus())
            assertFalse("The Android soft keyboard should not replace Yaman's embedded keys", activePanel.queryInputForTesting.showSoftInputOnFocus)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun tappingSearchInputAfterResultsRestoresKeyboardWithoutChangingQueryOrCaret() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        var visibilityRequests = 0
        try {
            scenario.onActivity { activity ->
                lateinit var view: GoogleSearchPanelView
                view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/search?q={query}",
                    onKeyboardVisibilityToggle = { visible ->
                        visibilityRequests++
                        view.setKeyboardVisible(visible)
                    },
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("search query")
                view.queryInputForTesting.setSelection(6)
                view.submitSearch()
                assertEquals(android.view.View.VISIBLE, view.resultsReturnButtonForTesting.visibility)

                view.queryInputForTesting.performClick()

                assertEquals("The tap should request keyboard restoration", 1, visibilityRequests)
                assertEquals("search query", view.queryTextForTesting)
                assertEquals(6, view.queryInputForTesting.selectionStart)
                assertEquals("Return to the regular keyboard", view.returnButtonForTesting.contentDescription.toString())
                assertEquals(android.view.View.GONE, view.resultsReturnButtonForTesting.visibility)
                assertEquals(android.view.View.GONE, view.webViewForTesting.visibility)
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 45_000L)
    fun insertButtonSendsSelectedWebViewTextWithoutChangingSearchQuery() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        val inserted = CountDownLatch(1)
        val selectedText = "How are you? And how is your day?"
        var textSentToHost: String? = null
        var queryAfterInsert = ""
        var insertButtonWidth = 0
        var insertButtonHeight = 0
        try {
            scenario.onActivity { activity ->
                val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("decoy", "clipboard must not be used"))
                lateinit var view: GoogleSearchPanelView
                view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/search?q={query}",
                    onInsertSelectedText = { text ->
                        textSentToHost = text
                        queryAfterInsert = view.queryTextForTesting
                        inserted.countDown()
                    },
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("query here")
                view.submitSearch()

                val insertButton = view.resultsInsertButtonForTesting
                assertEquals(android.view.View.VISIBLE, insertButton.visibility)
                val insertLayout = insertButton.layoutParams as android.widget.FrameLayout.LayoutParams
                assertTrue("Insert should be positioned at the results area's bottom-right", insertLayout.gravity and android.view.Gravity.RIGHT != 0)
                val resultsArea = view.resultsAreaForTesting
                assertTrue("Paste must float over Google results", insertButton.parent === resultsArea)
                assertTrue("The Search-restore arrow must float over Google results", view.resultsReturnButtonForTesting.parent === resultsArea)
                val restoreLayout = view.resultsReturnButtonForTesting.layoutParams as android.widget.FrameLayout.LayoutParams
                assertTrue("The restore arrow should stay at the results area's bottom-left", restoreLayout.gravity and android.view.Gravity.BOTTOM != 0 && restoreLayout.gravity and android.view.Gravity.LEFT != 0)
                assertEquals("The controls must overlay the WebView, not add rows", 3, resultsArea.childCount)
                val resultsAreaLayout = resultsArea.layoutParams as android.widget.LinearLayout.LayoutParams
                assertEquals("The results container keeps its existing weighted height", 0, resultsAreaLayout.height)
                assertEquals(1f, resultsAreaLayout.weight)
                insertButtonWidth = insertLayout.width
                insertButtonHeight = insertLayout.height

                val webView = view.webViewForTesting
                webView.stopLoading()
                webView.loadDataWithBaseURL(
                    "http://localhost:8080/search?q=query",
                    "<html><body><p id='selected'>$selectedText</p></body></html>",
                    "text/html",
                    "UTF-8",
                    null,
                )
                var attempts = 0
                lateinit var selectPageText: Runnable
                selectPageText = Runnable {
                    attempts++
                    webView.evaluateJavascript(
                        "(() => { const node = document.getElementById('selected'); if (!node) return ''; " +
                            "const range = document.createRange(); range.selectNodeContents(node); " +
                            "const selection = window.getSelection(); selection.removeAllRanges(); " +
                            "selection.addRange(range); return selection.toString(); })()",
                    ) { result ->
                        if (result == org.json.JSONObject.quote(selectedText)) {
                            insertButton.performClick()
                        } else if (attempts < 30) {
                            webView.postDelayed(selectPageText, 100)
                        }
                    }
                }
                webView.postDelayed(selectPageText, 100)
            }
            assertTrue("The selected webpage text should be returned to the host-insertion callback", inserted.await(10, TimeUnit.SECONDS))
            assertEquals(selectedText, textSentToHost)
            assertEquals("The Search query must not be modified", "query here", queryAfterInsert)
            assertTrue("The insert control must be a larger rectangle", insertButtonWidth >= 100 && insertButtonHeight >= 40)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun submittingQueryLoadsTheUrlInsideWebViewAndLeavesSearchFieldVisible() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        var loadedUrl: String? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/search?q={query}",
                )
                panel = view
                activity.setContentView(view)
                val inputTop = view.queryInputForTesting.top
                view.setQuery("hello world")
                view.submitSearch()
                loadedUrl = view.webViewForTesting.url
                assertEquals("The search field should not jump when submitting", inputTop, view.queryInputForTesting.top)
                assertEquals("Google content stays hidden until the direct page finishes loading", android.view.View.INVISIBLE, view.webViewForTesting.visibility)
                assertEquals(android.view.View.VISIBLE, view.resultsReturnButtonForTesting.visibility)
            }
            assertEquals("http://localhost:8080/search?q=hello+world", loadedUrl)
            val activePanel = checkNotNull(panel)
            assertEquals("hello world", activePanel.queryTextForTesting)
            assertTrue("The search field should remain visible", activePanel.queryInputForTesting.isShown)
            assertTrue("The search field should stay attached to the panel", activePanel.queryInputForTesting.parent != null)
            val panelColumn = activePanel.topBarForTesting.parent as android.widget.LinearLayout
            assertEquals("The search bar should be the first panel row", 0, panelColumn.indexOfChild(activePanel.topBarForTesting))
            assertTrue("Submitted results should appear below the search field", panelColumn.indexOfChild(activePanel.resultsAreaForTesting) > panelColumn.indexOfChild(activePanel.topBarForTesting))
            assertEquals(android.view.View.VISIBLE, activePanel.resultsAreaForTesting.visibility)
            assertEquals(android.view.View.VISIBLE, activePanel.resultsReturnButtonForTesting.visibility)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun searchExitButtonAndTransparentRestoreArrowHaveSeparateActions() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        var visibilityRequests = 0
        var exitRequests = 0
        try {
            scenario.onActivity { activity ->
                lateinit var view: GoogleSearchPanelView
                view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = { exitRequests++ },
                    initialUrl = "http://localhost:8080/search?q={query}",
                    onKeyboardVisibilityToggle = { visible ->
                        visibilityRequests++
                        view.setKeyboardVisible(visible)
                    },
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("show keyboard")
                view.submitSearch()
                assertEquals(android.graphics.Color.WHITE, view.returnButtonForTesting.imageTintList?.defaultColor)
                assertTrue("The Search exit control should be a circular themed button", view.returnButtonForTesting.background is android.graphics.drawable.GradientDrawable)
                assertTrue(
                    "The themed fill must keep a white keyboard glyph readable",
                    KeyboardAccentContrast.contrastRatio(view.returnButtonBackgroundColorForTesting, android.graphics.Color.WHITE) >= 4.5,
                )
                assertEquals("Return to the regular keyboard", view.returnButtonForTesting.contentDescription.toString())
                assertEquals(android.graphics.Color.rgb(220, 53, 69), view.resultsReturnButtonForTesting.imageTintList?.defaultColor)
                assertNull("The Search keyboard restore arrow should have no background", view.resultsReturnButtonForTesting.background)
                assertEquals("Show keyboard in Search", view.resultsReturnButtonForTesting.contentDescription.toString())
                assertEquals(android.view.View.VISIBLE, view.resultsReturnButtonForTesting.visibility)
                assertEquals(android.view.View.INVISIBLE, view.webViewForTesting.visibility)
                view.resultsReturnButtonForTesting.performClick()
                assertEquals(1, visibilityRequests)
                assertEquals(0, exitRequests)
                assertEquals(android.graphics.Color.WHITE, view.returnButtonForTesting.imageTintList?.defaultColor)
                assertEquals("Return to the regular keyboard", view.returnButtonForTesting.contentDescription.toString())
                assertEquals(android.view.View.GONE, view.webViewForTesting.visibility)
                assertEquals(android.view.View.GONE, view.resultsReturnButtonForTesting.visibility)
                view.submitSearch()
                view.returnButtonForTesting.performClick()
                assertEquals(1, visibilityRequests)
                assertEquals("The upper-left button exits Search rather than toggling its keyboard", 1, exitRequests)
                assertEquals("Return to the regular keyboard", view.returnButtonForTesting.contentDescription.toString())
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun directGoogleResultsRenderInsideTheExistingResultsArea() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/search?q={query}",
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("real result")
                view.submitSearch()
                view.webViewForTesting.loadDataWithBaseURL(
                    "http://localhost:8080/search?q=real+result",
                    """<!doctype html><html><body><main id="search"><h3><a href="https://example.org/">Real result from Google</a></h3></main></body></html>""",
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(panel)
                assertEquals(android.view.View.VISIBLE, view.webViewForTesting.visibility)
                assertEquals(android.view.View.VISIBLE, view.resultsReturnButtonForTesting.visibility)
                assertTrue("The search field should remain visible", view.queryInputForTesting.isShown)
                assertTrue(view.webViewForTesting.url.orEmpty().contains("/search?q=real+result"))
            }
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun blankSubmissionLeavesSearchPanelEmptyUntilAQueryIsEntered() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        var loadedUrl: String? = null
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/",
                )
                panel = view
                activity.setContentView(view)
                assertNull("The initial search panel should not load a provider homepage", view.webViewForTesting.url)
                view.submitSearch()
                loadedUrl = view.webViewForTesting.url
            }
            assertNull(loadedUrl)
            assertEquals("", checkNotNull(panel).queryTextForTesting)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun googleAccountOAuthNavigationIsBlockedWithAnExplanation() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: GoogleSearchPanelView? = null
        var loadedUrl: String? = null
        var note = ""
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "https://accounts.google.com/",
                )
                panel = view
                activity.setContentView(view)
                view.setQuery("login")
                view.submitSearch()
                loadedUrl = view.webViewForTesting.url
                note = view.infoNoteForTesting.text.toString()
            }
            assertFalse("OAuth sign-in destinations should not load in the embedded WebView", loadedUrl.orEmpty().contains("accounts.google.com"))
            assertTrue("The note should explain why the destination is blocked", note.isNotBlank())
            assertFalse("The search UI should not display Google branding", note.contains("Google", ignoreCase = true))
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun searchMicrophoneStartsVoiceInputWithoutChangingTheFieldPosition() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var voiceRequests = 0
        var panel: GoogleSearchPanelView? = null
        var idleVoiceDescription = ""
        try {
            scenario.onActivity { activity ->
                val view = GoogleSearchPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    initialUrl = "http://localhost:8080/",
                    onDictateSearch = { voiceRequests++ },
                )
                panel = view
                activity.setContentView(view)
                val inputTop = view.queryInputForTesting.top
                idleVoiceDescription = view.voiceSearchButtonForTesting.contentDescription.toString()
                view.voiceSearchButtonForTesting.performClick()
                assertEquals(inputTop, view.queryInputForTesting.top)
                view.setVoiceInputListening(true)
            }
            val activePanel = checkNotNull(panel)
            assertEquals(1, voiceRequests)
            assertTrue("The listening state should be reflected accessibly", idleVoiceDescription != activePanel.voiceSearchButtonForTesting.contentDescription.toString())
            assertTrue("The search field remains attached", activePanel.queryInputForTesting.parent != null)
        } finally {
            panel?.let { view -> runCatching { scenario.onActivity { view.destroy() } } }
            runCatching { scenario.close() }
        }
    }
}
