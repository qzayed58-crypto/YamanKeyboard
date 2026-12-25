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
import androidx.test.platform.app.InstrumentationRegistry
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceTranscriptionSettingsInstrumentedTest {
    @Test(timeout = 60_000L)
    fun voiceSettingsShowsAdjacentChoicesAndRoutesClipboardIntoOpenKeyField() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        var selectedVoiceProvider = "android"
        try {
            scenario.onActivity { activity ->
                activity.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                    .edit().putString("app_language", "en").commit()
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit

                    override fun onUiAction(action: String, value: String) {
                        when (action) {
                            "voice_settings_open" -> {
                                root.setPanel("voice_transcription")
                                root.showVoiceTranscriptionSettings()
                            }
                            "voice_settings_close" -> root.setPanel("set")
                            "voice_provider_select" -> {
                                selectedVoiceProvider = value
                                root.updateVoiceTranscriptionSettings(value, emptyList(), "")
                            }
                            "voice_key_add" -> root.updateVoiceTranscriptionSettings(
                                provider = selectedVoiceProvider,
                                groqKeys = emptyList(),
                                status = "Key saved locally.",
                            )
                        }
                    }
                })
                hostKeyboardAtBottom(activity, root)
                renderRoot(root, selectedVoiceProvider)
                root.setPanel("set")
                findExactText(root, "Voice").let { title ->
                    (((title.parent as View).parent as View)).performClick()
                }
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertFalse("The settings page should replace the keyboard until key entry", root.yamanKeyboardVisibleForTesting)
                assertTrue("Voice settings should be attached as a page", root.voiceApiKeySettingsPopupShowingForTesting)
                val settings = checkNotNull(root.voiceApiKeySettingsContentForTesting) as ViewGroup
                assertTrue("Voice settings should use a vertical scroll area", settings.getChildAt(1) is android.widget.ScrollView)

                val androidChoice = findExactText(settings, "Android")
                val groqChoice = findExactText(settings, "Groq")
                val geminiChoice = findExactText(settings, "Gemini")
                val cloudflareChoice = findExactText(settings, "Cloudflare")
                val deepgramChoice = findExactText(settings, "Deepgram")
                val firstRow = androidChoice.parent as ViewGroup
                assertEquals("First row should show Android, Groq, and Gemini", listOf("Android", "Groq", "Gemini"),
                    (0 until firstRow.childCount).map { (firstRow.getChildAt(it) as TextView).text.toString() })
                val secondRow = cloudflareChoice.parent as ViewGroup
                assertEquals("Second row should show Cloudflare and Deepgram", listOf("Cloudflare", "Deepgram"),
                    (0 until secondRow.childCount).map { (secondRow.getChildAt(it) as TextView).text.toString() })
                assertProviderChoice(androidChoice, selected = true)
                assertProviderChoice(groqChoice, selected = false)
                assertProviderChoice(geminiChoice, selected = false)
                assertProviderChoice(cloudflareChoice, selected = false)
                assertProviderChoice(deepgramChoice, selected = false)
                assertTrue("Android default should show its own page", runCatching {
                    findExactText(settings, "The existing Android system recognizer is the default voice provider.")
                }.isSuccess)

                groqChoice.performClick()
                assertEquals("groq", selectedVoiceProvider)
                assertProviderChoice(findExactText(settings, "Groq"), selected = true)
                assertTrue("Groq selection should show its key page", runCatching { findExactText(settings, "Groq API") }.isSuccess)
                val addButton = findExactText(settings, "Add +")
                assertTrue("The add action should be prominent", addButton.layoutParams.width >= (140 * activity.resources.displayMetrics.density).toInt())

                // Production refresh() updates page data and re-renders the root immediately after actions.
                renderRoot(root, selectedVoiceProvider)
                root.setPanel("voice_transcription")
                assertTrue("Refreshing must keep the voice settings page attached", root.voiceApiKeySettingsPopupShowingForTesting)
                assertFalse("Refreshing must not bring the keyboard over the settings page", root.yamanKeyboardVisibleForTesting)

                findExactText(checkNotNull(root.voiceApiKeySettingsContentForTesting) as ViewGroup, "Add +").performClick()
                assertFalse("The settings page should yield to the keyboard while entering a key", root.voiceApiKeySettingsPopupShowingForTesting)
                assertFalse("Key entry must not take focus away from Yaman's keyboard", root.voiceApiKeyEntryFocusableForTesting)
                assertTrue("Yaman's keyboard must be available while entering a key", root.yamanKeyboardVisibleForTesting)
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue("The add-key popup should appear above the keyboard", root.voiceApiKeyEntryPopupShowingForTesting)
                assertAboveKeyboard(root, checkNotNull(root.voiceApiKeyEntryContentForTesting), "voice key entry")

                // Exercise the production refresh path while the key-entry popup is active.
                renderRoot(root, selectedVoiceProvider)
                root.setPanel("voice_transcription")
                assertFalse("Refreshing must keep the settings page out of the keyboard area", root.voiceApiKeySettingsPopupShowingForTesting)
                assertTrue("Refreshing must not dismiss the key-entry window", root.voiceApiKeyEntryPopupShowingForTesting)
                assertTrue("Refreshing must not detach the keyboard", root.yamanKeyboardVisibleForTesting)

                val input = checkNotNull(root.voiceApiKeyInputForTesting)
                input.performClick()
                input.requestFocus()
                assertTrue("The voice API-key field should accept Yaman keyboard input", root.voiceApiKeyInputFocused)
                root.handleVoiceApiKeyInput(KeyAction.Text("TEST-ع"))
                assertEquals("Arabic typing should be rejected in voice key entry", "TEST-", input.text.toString())

                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("test voice API key", "VOICE-مفتاح-KEY"))
                checkNotNull(root.voiceApiKeyPasteButtonForTesting).performClick()
                assertEquals("Paste should reject Arabic and retain other voice-key characters", "TEST-VOICE--KEY", input.text.toString())
                input.text?.clear()
                assertTrue("Clipboard suggestions should route directly to the voice API key field", root.insertClipboardTextIntoOpenApiKeyField("!@#$[]{}-مفتاح"))
                assertEquals("Voice clipboard insertion must preserve other symbols and reject Arabic", "!@#$[]{}-", input.text.toString())
                assertTrue("Clipboard interaction must leave voice key entry open", root.voiceApiKeyEntryPopupShowingForTesting)

                checkNotNull(root.voiceApiKeyDoneButtonForTesting).performClick()
                assertFalse("Done should close key entry", root.voiceApiKeyEntryPopupShowingForTesting)
                assertTrue("Saving a key should restore the voice settings page", root.voiceApiKeySettingsPopupShowingForTesting)
                assertFalse("The page should replace the keyboard after saving", root.yamanKeyboardVisibleForTesting)
                findExactText(checkNotNull(root.voiceApiKeySettingsContentForTesting) as ViewGroup, "×")
                    .performClick()
                assertFalse("Closing voice settings should detach the settings page", root.voiceApiKeySettingsPopupShowingForTesting)
            }
        } finally {
            runCatching { scenario.onActivity { root.setPanel(null) } }
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun systemVoiceButtonModesHideForGroqAndReturnUnchangedForAndroid() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        var previousMode: String? = null
        var hadSavedMode = false
        var preferenceCaptured = false
        try {
            scenario.onActivity { activity ->
                val localPreferences = activity.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                hadSavedMode = localPreferences.contains(SystemVoiceButtonMode.PREFERENCE_KEY)
                previousMode = localPreferences.getString(SystemVoiceButtonMode.PREFERENCE_KEY, null)
                preferenceCaptured = true
                KeyboardPreferences.set(
                    activity,
                    SystemVoiceButtonMode.PREFERENCE_KEY,
                    SystemVoiceButtonMode.HOLD_TO_TALK.storedValue,
                )
                val savedMode = KeyboardPreferences.read(activity).systemVoiceButtonMode
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                activity.setContentView(root)
                renderRoot(root, provider = "groq", systemVoiceButtonMode = savedMode)
                root.setPanel("set")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue("Groq should hide system-only button modes", runCatching { findExactText(root, "Press and hold") }.isFailure)

                val savedMode = KeyboardPreferences.read(activity).systemVoiceButtonMode
                renderRoot(root, provider = "android", systemVoiceButtonMode = savedMode)
                root.setPanel("set")
                assertEquals("The local Android mode should reappear unchanged", "Press and hold", findExactText(root, "Press and hold").text.toString())
            }
        } finally {
            if (preferenceCaptured) runCatching {
                scenario.onActivity { activity ->
                    val editor = activity.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE).edit()
                    if (hadSavedMode) editor.putString(SystemVoiceButtonMode.PREFERENCE_KEY, previousMode)
                    else editor.remove(SystemVoiceButtonMode.PREFERENCE_KEY)
                    editor.commit()
                }
            }
            runCatching { scenario.close() }
        }
    }

    private fun renderRoot(
        root: KeyboardRootView,
        provider: String = "android",
        systemVoiceButtonMode: SystemVoiceButtonMode = SystemVoiceButtonMode.CONTINUOUS,
    ) {
        root.render(
            prefs = KeyboardPreferences(appLanguage = "en", systemVoiceButtonMode = systemVoiceButtonMode),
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
            voiceTranscriptionProvider = provider,
            voiceGroqApiKeys = emptyList<VoiceTranscriptionApiKeySummary>(),
        )
    }

    private fun assertAboveKeyboard(root: KeyboardRootView, popup: View, label: String) {
        val location = IntArray(2)
        popup.getLocationOnScreen(location)
        val gap = root.keyboardTopRowOnScreenForTesting - (location[1] + popup.height)
        val expectedGap = (6 * root.resources.displayMetrics.density + 0.5f).toInt()
        assertTrue(
            "$label must sit above the keyboard's top row with a small gap (gap=$gap, expected=$expectedGap)",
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
