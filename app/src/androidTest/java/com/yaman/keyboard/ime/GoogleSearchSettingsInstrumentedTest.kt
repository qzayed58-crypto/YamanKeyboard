package com.yaman.keyboard.ime

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoogleSearchSettingsInstrumentedTest {
    @Test(timeout = 60_000L)
    fun searchPageAndQuerySurviveTemporaryExternalBrowserSuspension() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en", googleSearchUrl = "about:blank"),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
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
                root.setGoogleSearchMode(true)
                val originalPanel = checkNotNull(root.googleSearchPanelForTesting)
                root.setGoogleSearchQuery("saved search")

                root.setGoogleSearchSuspended(true)
                assertSame("The search panel should be retained while Chrome is open", originalPanel, root.googleSearchPanelForTesting)
                assertEquals("saved search", originalPanel.queryTextForTesting)

                root.setGoogleSearchSuspended(false)
                assertSame("Returning should reattach the same search panel", originalPanel, root.googleSearchPanelForTesting)
                assertEquals("saved search", originalPanel.queryTextForTesting)
                root.setGoogleSearchMode(false)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun hidingSearchKeyboardLeavesSearchFieldVisible() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en"),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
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
                root.setGoogleSearchMode(true)
                val panel = checkNotNull(root.googleSearchPanelForTesting)

                root.setGoogleSearchKeyboardVisible(true)
                assertTrue(root.googleSearchKeyboardVisibleForTesting)
                root.setGoogleSearchKeyboardVisible(false)

                assertFalse(root.googleSearchKeyboardVisibleForTesting)
                assertSame("The search panel must remain attached when the key grid is hidden", panel, root.googleSearchPanelForTesting)
                assertTrue("The search field must remain visible", panel.queryInputForTesting.isShown)
                root.setGoogleSearchMode(false)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun searchUrlIsFourthSettingAndItsEditorKeepsKeyboardAvailable() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                var lastAction = ""
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) { lastAction = action }
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en"),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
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
                root.setPanel("set")

                val textOrder = mutableListOf<String>()
                collectText(root, textOrder)
                val expectedOrder = listOf("Calculator", "Yaman account", "Translation", "Search URL")
                val positions = expectedOrder.map(textOrder::indexOf)
                assertTrue("All four setting cards should be rendered: $textOrder", positions.all { it >= 0 })
                assertTrue("Search URL should follow the first three cards: $textOrder", positions.zipWithNext().all { (a, b) -> a < b })

                val searchTitle = findExactText(root, "Search URL")
                val settingsCard = ((searchTitle.parent as View).parent as View)
                settingsCard.performClick()
                assertEquals("google_search_url_open", lastAction)

                root.setPanel("google_search_url")
                assertTrue("The URL editor should keep Yaman's keyboard under the field", root.googleSearchUrlEditorKeyboardVisibleForTesting)
                val input = checkNotNull(root.googleSearchUrlInputForTesting)
                input.requestFocus()
                assertTrue("The URL input should accept keyboard input when focused", root.googleSearchUrlInputIsFocused)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    private fun findExactText(root: ViewGroup, text: String): TextView {
        val matches = ArrayList<View>()
        root.findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT)
        return matches.filterIsInstance<TextView>().first { it.text.toString() == text }
    }

    private fun collectText(view: View, output: MutableList<String>) {
        if (view is TextView) view.text?.toString()?.let(output::add)
        if (view is ViewGroup) for (index in 0 until view.childCount) collectText(view.getChildAt(index), output)
    }
}
