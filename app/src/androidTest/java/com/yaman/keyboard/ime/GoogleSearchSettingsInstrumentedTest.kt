package com.yaman.keyboard.ime

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaman.keyboard.ai.AiAnswerProvider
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
    fun searchFieldStaysFixedAboveSuggestionsAndNormalToolbarWhileTypingAndSearching() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                lateinit var root: KeyboardRootView
                var voiceRequests = 0
                var toolbarMicRequests = 0
                var searchExitRequests = 0
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        if (action == "google_search_voice") voiceRequests++
                        if (action == "tool" && value == "mic") toolbarMicRequests++
                        if (action == "google_search_close") {
                            searchExitRequests++
                            root.setGoogleSearchMode(false)
                        }
                    }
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
                val searchBody = panel.parent as ViewGroup
                val bodyContainer = searchBody.parent as View
                val keyboardRegionHeight = bodyContainer.layoutParams.height
                assertSame("Search results and field belong at the top of the search stack", panel, searchBody.getChildAt(0))
                assertSame("The normal suggestions row must follow the search field", root.suggestionRowForTesting, searchBody.getChildAt(1))
                assertSame("The normal toolbar must follow the suggestions", root.toolbarForTesting, searchBody.getChildAt(2))
                assertSame("The key grid must remain below the toolbar", root.keyboardForTesting, searchBody.getChildAt(3))
                val inputTop = panel.queryInputForTesting.top
                root.setGoogleSearchQuery("saved search")
                assertTrue("The normal key grid should remain visible", root.googleSearchKeyboardVisibleForTesting)
                assertEquals(View.VISIBLE, root.keyboardForTesting.visibility)
                assertEquals("No empty suggestion row should be reserved", View.GONE, root.suggestionRowForTesting.visibility)
                val toolbarTags = (0 until root.toolbarForTesting.childCount).mapNotNull {
                    root.toolbarForTesting.getChildAt(it).tag as? String
                }.toSet()
                assertTrue("Clipboard must remain available", "clip" in toolbarTags)
                assertTrue("The keyboard voice button must remain available", "mic" in toolbarTags)
                assertTrue("Google Search must remain available", "google" in toolbarTags)
                assertFalse("The separate AI button must be removed", "ai" in toolbarTags)
                assertEquals("saved search", panel.queryTextForTesting)
                panel.queryInputForTesting.performClick()
                root.submitGoogleSearch()
                assertFalse("Search submission should hide the embedded key grid", root.googleSearchKeyboardVisibleForTesting)
                assertEquals(View.GONE, root.keyboardForTesting.visibility)
                assertEquals("Return to the regular keyboard", panel.returnButtonForTesting.contentDescription.toString())
                assertTrue("The Search exit control should have a circular themed background", panel.returnButtonForTesting.background is GradientDrawable)
                assertEquals(Color.WHITE, panel.returnButtonForTesting.imageTintList?.defaultColor)
                assertEquals("The fixed search bar should expand into the original keyboard-region height", keyboardRegionHeight, panel.layoutParams.height)
                assertEquals("The result view must replace, not shrink or add to, the original keyboard area", keyboardRegionHeight, bodyContainer.layoutParams.height)
                assertEquals("Search should hide suggestions below the persistent search row", View.GONE, root.suggestionRowForTesting.visibility)
                assertEquals("Search should hide the normal toolbar below the persistent search row", View.GONE, root.toolbarForTesting.visibility)
                assertEquals("The small return arrow should appear in the results area", View.VISIBLE, panel.resultsReturnButtonForTesting.visibility)
                assertEquals("The search row microphone stays available", View.VISIBLE, panel.voiceSearchButtonForTesting.visibility)
                panel.voiceSearchButtonForTesting.performClick()
                assertEquals(1, voiceRequests)
                assertEquals("The search field should not move after input or search", inputTop, panel.queryInputForTesting.top)
                assertSame(panel, root.googleSearchPanelForTesting)
                panel.resultsReturnButtonForTesting.performClick()
                assertTrue("The chevron should restore the embedded keyboard", root.googleSearchKeyboardVisibleForTesting)
                assertEquals(View.VISIBLE, root.keyboardForTesting.visibility)
                assertEquals(View.VISIBLE, root.toolbarForTesting.visibility)
                assertEquals(View.GONE, panel.resultsReturnButtonForTesting.visibility)
                root.setGoogleSearchKeyboardVisible(false)
                assertFalse(root.googleSearchKeyboardVisibleForTesting)
                assertEquals(View.GONE, root.toolbarForTesting.visibility)
                panel.returnButtonForTesting.performClick()
                assertEquals("The keyboard icon in the search row exits Search", 1, searchExitRequests)
                assertFalse("Search mode should end", root.googleSearchKeyboardVisibleForTesting)
                assertTrue("The ordinary keyboard should be restored", root.yamanKeyboardVisibleForTesting)
                assertEquals("The regular toolbar microphone remains part of the normal layout", 0, toolbarMicRequests)
                assertSame("The normal suggestions row must return to the root when search closes", root, root.suggestionRowForTesting.parent)
                assertSame("The normal toolbar must return to its original root row", root, root.toolbarForTesting.parent)
                assertEquals(1, root.indexOfChild(root.toolbarForTesting))
                assertEquals(View.GONE, root.suggestionRowForTesting.visibility)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun hiddenGoogleSearchAndAiKeyboardsAreRestoredWhenReturningToNormalTyping() {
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
                root.setGoogleSearchKeyboardVisible(false)
                assertEquals(View.GONE, root.keyboardForTesting.visibility)
                root.setGoogleSearchMode(false)
                assertEquals("Closing hidden Google Search must restore the keys", View.VISIBLE,
                    root.keyboardForTesting.visibility)

                root.setPanel("ai")
                root.setAiKeyboardVisible(false)
                assertEquals(View.GONE, root.keyboardForTesting.visibility)
                root.setPanel(null)
                assertEquals("Leaving AI must restore the reused key grid", View.VISIBLE,
                    root.keyboardForTesting.visibility)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun searchShowsFourSuggestionsAndTappingOneReplacesOnlyTheCurrentWordWithSpacing() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                lateinit var root: KeyboardRootView
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        if (action == "google_suggestion") root.applyGoogleSearchSuggestion(value)
                    }
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en"),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
                    suggested = listOf("one", "two", "three", "four", "five", "six", "seven"),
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
                val suggestionRow = root.suggestionRowForTesting as ViewGroup
                val searchPanel = checkNotNull(root.googleSearchPanelForTesting)
                val searchBody = searchPanel.parent as ViewGroup
                assertSame(searchPanel, searchBody.getChildAt(0))
                assertSame(suggestionRow, searchBody.getChildAt(1))
                assertSame("The normal toolbar must sit below the four suggestions", root.toolbarForTesting, searchBody.getChildAt(2))
                assertSame(root.keyboardForTesting, searchBody.getChildAt(3))
                assertEquals(4, suggestionRow.childCount)
                assertEquals(
                    listOf("four", "five", "six", "seven"),
                    (0 until suggestionRow.childCount).map { (suggestionRow.getChildAt(it) as TextView).text.toString() },
                )
                val toolbarTags = (0 until root.toolbarForTesting.childCount).mapNotNull {
                    root.toolbarForTesting.getChildAt(it).tag as? String
                }.toSet()
                assertTrue("The regular microphone control must be shown", "mic" in toolbarTags)
                assertTrue("The regular clipboard control must be shown", "clip" in toolbarTags)
                assertEquals(View.VISIBLE, root.keyboardForTesting.visibility)
                val suggestion = suggestionRow.getChildAt(1) as TextView
                root.setGoogleSearchQuery("old query")
                suggestion.performClick()
                val expectedQuery = "old ${suggestion.text} "
                assertEquals("Only the current word should be replaced, followed by one space", expectedQuery,
                    root.googleSearchPanelForTesting?.queryTextForTesting)
                assertEquals(expectedQuery.length, root.googleSearchPanelForTesting?.queryInputForTesting?.selectionStart)
                assertEquals(expectedQuery.length, root.googleSearchPanelForTesting?.queryInputForTesting?.selectionEnd)
                assertTrue(root.googleSearchPanelForTesting?.queryInputForTesting?.parent != null)
                root.setGoogleSearchMode(false)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun settingsDoNotExposeACustomSearchUrlAndGoogleRemainsTheDefaultProvider() {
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
                root.setPanel("set")

                val textOrder = mutableListOf<String>()
                collectText(root, textOrder)
                assertFalse("The custom Search URL setting should no longer appear", textOrder.contains("Search URL"))
                assertFalse("The Arabic custom search link setting should no longer appear", textOrder.contains("رابط البحث"))
                assertFalse("The separate AI API-key section should no longer appear", textOrder.contains("AI API keys"))
                assertFalse("The Arabic AI API-key section should no longer appear", textOrder.contains("مفاتيح AI"))
                assertEquals("https://www.google.com/", GoogleSearchUrlPolicy.DEFAULT_URL)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun aiApiKeyEntryPastesAndStaysAboveUsableKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        var selectedProvider = AiAnswerProvider.GEMINI
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        if (action == "ai_provider_select") {
                            selectedProvider = AiAnswerProvider.fromStored(value)
                            root.updateAiApiKeySettings(emptyList(), emptyList(), emptyList(), "", selectedProvider)
                        }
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
                val geminiChoice = findExactText(settings, "Gemini")
                val groqChoice = findExactText(settings, "Groq")
                assertEquals("The AI selector must contain exactly Gemini and Groq", listOf("Gemini", "Groq"),
                    (geminiChoice.parent as ViewGroup).let { row ->
                        (0 until row.childCount).map { (row.getChildAt(it) as TextView).text.toString() }
                    })
                assertProviderChoice(geminiChoice, selected = true)
                assertProviderChoice(groqChoice, selected = false)
                findExactText(settings, "Gemini API")
                assertTrue("Only the selected provider key page should be shown", runCatching { findExactText(settings, "Groq API") }.isFailure)
                assertTrue("Google Search must not appear as an AI API-key choice", runCatching { findExactText(settings, "Gemini + Search") }.isFailure)
                groqChoice.performClick()
                assertEquals(AiAnswerProvider.GROQ, selectedProvider)
                assertProviderChoice(findExactText(settings, "Groq"), selected = true)
                assertProviderChoice(findExactText(settings, "Gemini"), selected = false)
                assertTrue("Selecting Groq opens its separate key page", runCatching { findExactText(settings, "Groq API") }.isSuccess)
                assertTrue("The Gemini page should be hidden while Groq is selected", runCatching { findExactText(settings, "Gemini API") }.isFailure)
                findExactText(settings, "Gemini").performClick()
                assertEquals(AiAnswerProvider.GEMINI, selectedProvider)
                val geminiCard = findExactText(settings, "Gemini API").parent as ViewGroup
                val englishAddButtons = ArrayList<View>()
                val arabicAddButtons = ArrayList<View>()
                settings.findViewsWithText(englishAddButtons, "+ Add key", View.FIND_VIEWS_WITH_TEXT)
                settings.findViewsWithText(arabicAddButtons, "+ إضافة مفتاح", View.FIND_VIEWS_WITH_TEXT)
                assertEquals("The selected AI provider page should have one centered add button", 1, englishAddButtons.size + arabicAddButtons.size)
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
                assertTrue("Clipboard suggestions should route directly to an open AI key field", root.insertClipboardTextIntoOpenApiKeyField("!@#$[]{}-مفتاح"))
                assertEquals("Clipboard insertion must preserve non-Arabic symbols and reject Arabic", "TEST--KEY!@#$[]{}-", input.text.toString())
                assertTrue("Clipboard interaction must leave the AI key popup open", root.aiApiKeyEntryPopupShowingForTesting)
                input.clearFocus()
                input.performClick()
                input.requestFocus()
                assertTrue("The API-key field should receive focus", root.aiApiKeyInputFocused)
                assertTrue("Tapping the API-key field must leave Yaman's keyboard visible", root.yamanKeyboardVisibleForTesting)
                root.handleAiApiKeyInput(KeyAction.Text("عx"))
                assertEquals("Yaman's keyboard should reject Arabic and keep typing", "TEST--KEY!@#$[]{}-x", input.text.toString())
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
                val geminiChoice = findExactText(settings, "Gemini")
                val groqChoice = findExactText(settings, "Groq")
                assertProviderChoice(geminiChoice, selected = false)
                assertProviderChoice(groqChoice, selected = true)
                assertTrue("Only the selected Groq translation key page should be shown", runCatching { findExactText(settings, "Groq API") }.isSuccess)
                assertTrue("The Gemini translation page should be hidden", runCatching { findExactText(settings, "Gemini API") }.isFailure)
                geminiChoice.performClick()
                assertEquals("translation_provider_select", lastUiAction)
                assertEquals(TranslationApiProvider.GEMINI.storedValue, lastUiValue)
                val addButtons = ArrayList<View>()
                settings.findViewsWithText(addButtons, "+ Add key", View.FIND_VIEWS_WITH_TEXT)
                if (addButtons.isEmpty()) settings.findViewsWithText(addButtons, "+ إضافة مفتاح", View.FIND_VIEWS_WITH_TEXT)
                assertEquals("Only the selected translation provider should expose its Add key button", 1, addButtons.size)
                val groqCard = findExactText(settings, "Groq API").parent as ViewGroup
                val add = if (runCatching { findExactText(groqCard, "+ Add key") }.isSuccess) {
                    findExactText(groqCard, "+ Add key")
                } else findExactText(groqCard, "+ إضافة مفتاح")
                assertTrue(
                    "The selected provider Add button should be centered in its frame",
                    add.layoutParams.width >= (140 * root.resources.displayMetrics.density).toInt(),
                )
                // Keep the selected Groq page active; its add action must open the matching key field.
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
                assertTrue("Clipboard suggestions should route to the translation key field", root.insertClipboardTextIntoOpenApiKeyField("!@#$-مفتاح-[]{}"))
                assertEquals("Translation key insertion must reject Arabic and preserve other symbols", "TEST--TRANSLATION-KEY!@#$--[]{}", input.text.toString())
                assertTrue("Clipboard interaction must leave translation key entry open", root.translationKeyEntryContentForTesting != null)
                assertTrue("The Yaman keyboard should remain visible for typing", root.yamanKeyboardVisibleForTesting)
                root.handleTranslationApiKeyInput(KeyAction.Text("عx"))
                assertEquals("Typing should reject Arabic and continue after paste", "TEST--TRANSLATION-KEY!@#$--[]{}x", input.text.toString())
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

    private fun assertProviderChoice(choice: TextView, selected: Boolean) {
        val color = (choice.background as GradientDrawable).color?.defaultColor
        if (selected) {
            assertEquals("The selected provider should always be green", ApiKeyUiPalette.SELECTED_PROVIDER_GREEN, color)
            assertEquals("The selected provider label should remain readable", Color.WHITE, choice.currentTextColor)
        } else {
            assertTrue("Inactive provider choices should use the theme background, not green", color != ApiKeyUiPalette.SELECTED_PROVIDER_GREEN)
        }
    }
}
