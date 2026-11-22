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
    fun searchPanelAndQuerySurviveHidingAndShowingKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                lateinit var root: KeyboardRootView
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        when (action) {
                            "google_search_show_keyboard" -> root.setGoogleSearchKeyboardVisible(true)
                            "google_search_hide_keyboard" -> root.setGoogleSearchKeyboardVisible(false)
                        }
                    }
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en", googleSearchUrl = "https://example.com/"),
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
                root.setGoogleSearchQuery("saved search")
                assertTrue("Tapping the query should show the keyboard", root.googleSearchKeyboardVisibleForTesting)

                panel.keyboardToggleButtonForTesting.performClick()
                assertFalse(root.googleSearchKeyboardVisibleForTesting)
                assertEquals("⌃", panel.keyboardToggleButtonForTesting.text.toString())
                assertSame("The search panel should remain attached while keys are hidden", panel, root.googleSearchPanelForTesting)
                assertEquals("saved search", panel.queryTextForTesting)
                assertTrue("The search field must remain visible", panel.queryInputForTesting.isShown)

                panel.keyboardToggleButtonForTesting.performClick()
                assertTrue(root.googleSearchKeyboardVisibleForTesting)
                assertEquals("⌄", panel.keyboardToggleButtonForTesting.text.toString())
                panel.keyboardToggleButtonForTesting.performClick()
                assertFalse(root.googleSearchKeyboardVisibleForTesting)
                panel.queryInputForTesting.performClick()
                assertTrue("Tapping the search field should restore keys without closing search", root.googleSearchKeyboardVisibleForTesting)
                assertSame(panel, root.googleSearchPanelForTesting)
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

    @Test(timeout = 60_000L)
    fun aiApiKeyEntryKeepsYamanKeyboardVisibleWhenFieldIsFocused() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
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
                root.setPanel("ai_api_keys")
            }

            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                assertTrue("Opening AI API-key settings must leave Yaman's keyboard in the view", root.yamanKeyboardVisibleForTesting)
                root.showAiApiKeySettings()
                root.showAiApiKeyEntryForTesting()
                val input = checkNotNull(root.aiApiKeyInputForTesting)
                assertTrue("The key-entry dialog should be visible", root.aiApiKeyEntryPopupShowingForTesting)
                assertFalse("The settings list must not cover Yaman's keyboard while entering a key", root.aiApiKeySettingsPopupShowingForTesting)
                input.clearFocus()
                input.performClick()
                input.requestFocus()
                assertTrue("The API-key field should receive focus", root.aiApiKeyInputFocused)
                assertTrue("Tapping the API-key field must leave Yaman's keyboard visible", root.yamanKeyboardVisibleForTesting)
                root.handleAiApiKeyInput(KeyAction.Text("x"))
                assertEquals("Yaman's keyboard should type into the focused API-key field", "x", input.text.toString())
            }
        } finally {
            runCatching { scenario.onActivity { root.setPanel(null) } }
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
