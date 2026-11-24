package com.yaman.keyboard.ime

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaman.keyboard.translate.TranslationApiProvider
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
    fun aiApiKeyEntryPastesAndStaysAboveUsableKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                hostKeyboardAtBottom(activity, root)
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
                assertFalse("The scrollable AI settings page should occupy the keyboard area", root.yamanKeyboardVisibleForTesting)
                root.showAiApiKeySettings()
                assertTrue("The AI settings page should be attached inside the keyboard area", root.aiApiKeySettingsPopupShowingForTesting)
                val settings = checkNotNull(root.aiApiKeySettingsPageForTesting) as ViewGroup
                val scroll = settings.getChildAt(1) as? android.widget.ScrollView
                assertTrue("AI settings should use a vertical scroll area", scroll != null)
                assertTrue("AI settings should scroll through both provider cards", checkNotNull(scroll).canScrollVertically(1))
                val geminiCardTitle = findExactText(settings, "Gemini API")
                val groqCardTitle = findExactText(settings, "Groq API")
                assertTrue("Gemini and Groq keys should be in separate API frames", geminiCardTitle.parent !== groqCardTitle.parent)
                val englishAddButtons = ArrayList<View>()
                val arabicAddButtons = ArrayList<View>()
                settings.findViewsWithText(englishAddButtons, "+ Add key", View.FIND_VIEWS_WITH_TEXT)
                settings.findViewsWithText(arabicAddButtons, "+ إضافة مفتاح", View.FIND_VIEWS_WITH_TEXT)
                assertEquals("Each AI API frame should have its own centered add button", 2, englishAddButtons.size + arabicAddButtons.size)
                val geminiCard = geminiCardTitle.parent as ViewGroup
                val addLabel = if (englishAddButtons.isNotEmpty()) "+ Add key" else "+ إضافة مفتاح"
                assertTrue("Pressing Gemini Add should be handled", findExactText(geminiCard, addLabel).performClick())
                assertTrue("The keyboard must reappear immediately after pressing Add", root.yamanKeyboardVisibleForTesting)
            }
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val input = checkNotNull(root.aiApiKeyInputForTesting)
                assertTrue("The key-entry dialog should be visible", root.aiApiKeyEntryPopupShowingForTesting)
                assertFalse("The settings page should yield to the keyboard during key entry", root.aiApiKeySettingsPopupShowingForTesting)
                assertTrue("Adding an AI key must leave Yaman's keyboard visible", root.yamanKeyboardVisibleForTesting)
                assertFalse("The key-entry popup must leave touches available to the keyboard", root.aiApiKeyEntryFocusableForTesting)
                assertPopupAboveKeyboard(root, checkNotNull(root.aiApiKeyEntryContentForTesting), "AI")
                assertApiKeyActionLabels(
                    checkNotNull(root.aiApiKeyDoneButtonForTesting) as TextView,
                    checkNotNull(root.aiApiKeyPasteButtonForTesting) as TextView,
                    checkNotNull(root.aiApiKeyCancelButtonForTesting) as TextView,
                    "AI",
                )
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("test API key", "TEST-مفتاح-KEY"))
                root.aiApiKeyPasteButtonForTesting?.performClick()
                assertEquals("Paste should reject Arabic while retaining the rest of the AI key", "TEST--KEY", input.text.toString())
                input.clearFocus()
                input.performClick()
                input.requestFocus()
                assertTrue("The API-key field should receive focus", root.aiApiKeyInputFocused)
                assertTrue("Tapping the API-key field must leave Yaman's keyboard visible", root.yamanKeyboardVisibleForTesting)
                root.handleAiApiKeyInput(KeyAction.Text("عx"))
                assertEquals("Yaman's keyboard should reject Arabic and keep typing", "TEST--KEYx", input.text.toString())
                val entryContent = checkNotNull(root.aiApiKeyEntryContentForTesting)
                root.setPanel("calculator")
                assertTrue("The AI key-entry popup should survive switching to Calculator", root.aiApiKeyEntryPopupShowingForTesting)
                assertSame(entryContent, root.aiApiKeyEntryContentForTesting)
                root.setPanel("ai_api_keys")
                root.aiApiKeyCancelButtonForTesting?.performClick()
                assertFalse("Cancel should close the AI key-entry popup", root.aiApiKeyEntryPopupShowingForTesting)
            }
        } finally {
            runCatching { scenario.onActivity { root.setPanel(null) } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun translationApiKeyEntryPastesAndStaysAboveUsableKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        var lastUiAction = ""
        var lastUiValue = ""
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        lastUiAction = action
                        lastUiValue = value
                    }
                })
                hostKeyboardAtBottom(activity, root)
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
                    translationApiProvider = TranslationApiProvider.GROQ,
                )
                root.setPanel("translation_keys")
            }
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                assertFalse("The scrollable translation page should occupy the keyboard area", root.yamanKeyboardVisibleForTesting)
                val settings = checkNotNull(root.translationKeysPageForTesting) as ViewGroup
                val scroll = settings.getChildAt(1) as? android.widget.ScrollView
                assertTrue("Translation settings should use a vertical scroll area", scroll != null)
                assertTrue("The separate Gemini and Groq frames should scroll", checkNotNull(scroll).canScrollVertically(1))
                val geminiTitle = findExactText(settings, "Gemini API")
                val groqTitle = findExactText(settings, "Groq API")
                assertTrue("Gemini and Groq must have separate translation frames", geminiTitle.parent !== groqTitle.parent)
                assertTrue("Only the selected Groq provider should show active", runCatching { findExactText(groqTitle.parent as ViewGroup, "✓ Active provider") }.isSuccess)
                assertTrue("The unselected Gemini provider should offer activation", runCatching { findExactText(geminiTitle.parent as ViewGroup, "Use Gemini") }.isSuccess)
                findExactText(geminiTitle.parent as ViewGroup, "Use Gemini").performClick()
                assertEquals("translation_provider_select", lastUiAction)
                assertEquals(TranslationApiProvider.GEMINI.storedValue, lastUiValue)
                val addButtons = ArrayList<View>()
                settings.findViewsWithText(addButtons, "+ Add key", View.FIND_VIEWS_WITH_TEXT)
                if (addButtons.isEmpty()) settings.findViewsWithText(addButtons, "+ إضافة مفتاح", View.FIND_VIEWS_WITH_TEXT)
                assertEquals("Each translation provider should have its own Add key button", 2, addButtons.size)
                val geminiCard = geminiTitle.parent as ViewGroup
                val add = if (runCatching { findExactText(geminiCard, "+ Add key") }.isSuccess) {
                    findExactText(geminiCard, "+ Add key")
                } else {
                    findExactText(geminiCard, "+ إضافة مفتاح")
                }
                assertTrue(
                    "The Gemini Add button should be centered in its frame",
                    add.layoutParams.width >= (140 * root.resources.displayMetrics.density).toInt(),
                )
                assertTrue("Pressing translation Add should be handled", add.performClick())
                assertTrue("The keyboard must reappear immediately after pressing Add", root.yamanKeyboardVisibleForTesting)
            }
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val input = checkNotNull(root.translationApiKeyInputForTesting)
                assertTrue("Adding a translation key must leave Yaman's keyboard visible", root.yamanKeyboardVisibleForTesting)
                assertFalse("The translation key popup must leave touches available to the keyboard", root.translationKeyEntryFocusableForTesting)
                assertPopupAboveKeyboard(root, checkNotNull(root.translationKeyEntryContentForTesting), "translation")
                val paste = checkNotNull(root.translationApiKeyPasteButtonForTesting) as TextView
                assertApiKeyActionLabels(
                    checkNotNull(root.translationApiKeyDoneButtonForTesting) as TextView,
                    paste,
                    checkNotNull(root.translationApiKeyCancelButtonForTesting) as TextView,
                    "translation",
                )
                input.performClick()
                input.requestFocus()
                assertTrue("The key field should remain ready for keyboard input", root.translationKeyInputFocused)
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("test API key", "TEST-مفتاح-TRANSLATION-KEY"))
                paste.performClick()
                assertEquals("Paste should reject Arabic while retaining the rest of the translation key", "TEST--TRANSLATION-KEY", input.text.toString())
                assertTrue("The Yaman keyboard should remain visible for typing", root.yamanKeyboardVisibleForTesting)
                root.handleTranslationApiKeyInput(KeyAction.Text("عx"))
                assertEquals("Typing should reject Arabic and continue after paste", "TEST--TRANSLATION-KEYx", input.text.toString())
                val entryContent = checkNotNull(root.translationKeyEntryContentForTesting)
                root.setPanel("calculator")
                assertSame("The translation key popup should survive switching to Calculator", entryContent, root.translationKeyEntryContentForTesting)
                root.setPanel("translation_keys")
                root.translationApiKeyCancelButtonForTesting?.performClick()
                assertEquals("Cancel should close the translation key popup", null, root.translationKeyEntryContentForTesting)
                val currentSettings = checkNotNull(root.translationKeysPageForTesting) as ViewGroup
                val groqCard = findExactText(currentSettings, "Groq API").parent as ViewGroup
                val groqAdd = if (runCatching { findExactText(groqCard, "+ Add key") }.isSuccess) {
                    findExactText(groqCard, "+ Add key")
                } else {
                    findExactText(groqCard, "+ إضافة مفتاح")
                }
                groqAdd.performClick()
                root.handleTranslationApiKeyInput(KeyAction.Text("gsk-test"))
                root.translationApiKeyDoneButtonForTesting?.performClick()
                assertEquals("translation_key_add", lastUiAction)
                assertEquals("groq|gsk-test", lastUiValue)
                assertEquals("Done should close the Groq key-entry popup", null, root.translationKeyEntryContentForTesting)
            }
        } finally {
            runCatching { scenario.onActivity { root.setPanel(null) } }
            runCatching { scenario.close() }
        }
    }

    private fun assertApiKeyActionLabels(done: TextView, paste: TextView, cancel: TextView, label: String) {
        val labels = Triple(done.text.toString(), paste.text.toString(), cancel.text.toString())
        assertTrue(
            "$label API-key actions should be localized together as Done/Paste/Cancel or تم/لصق/إلغاء (was $labels)",
            labels == Triple("Done", "Paste", "Cancel") || labels == Triple("تم", "لصق", "إلغاء"),
        )
    }

    private fun assertPopupAboveKeyboard(root: KeyboardRootView, popup: View, label: String) {
        val location = IntArray(2)
        popup.getLocationOnScreen(location)
        val gap = root.keyboardTopRowOnScreenForTesting - (location[1] + popup.height)
        val expectedGap = (6 * root.resources.displayMetrics.density + 0.5f).toInt()
        assertTrue(
            "$label key-entry popup must sit above the keyboard's top row with a small gap (gap=$gap, expected=$expectedGap)",
            kotlin.math.abs(gap - expectedGap) <= 2,
        )
    }

    private fun hostKeyboardAtBottom(activity: Activity, root: KeyboardRootView) {
        val container = FrameLayout(activity)
        container.addView(
            root,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM),
        )
        activity.setContentView(container)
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
