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
    fun voiceSettingsScrollAndKeyEntryFloatsAboveKeyboardAcrossRefreshes() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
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
                            "voice_key_add" -> root.updateVoiceTranscriptionSettings(
                                provider = "android",
                                groqKeys = emptyList(),
                                geminiKeys = emptyList(),
                                status = "Key saved locally.",
                            )
                        }
                    }
                })
                hostKeyboardAtBottom(activity, root)
                renderRoot(root)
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
                val scroll = settings.getChildAt(1) as? android.widget.ScrollView
                assertTrue("Voice settings should use a vertical scroll area", scroll != null)
                assertTrue("The page should be vertically scrollable", checkNotNull(scroll).canScrollVertically(1))

                val groqRow = findExactText(settings, "Groq API").parent as View
                val geminiRow = findExactText(settings, "Gemini API").parent as View
                assertTrue("Groq and Gemini should be in separate API cards", groqRow.parent !== geminiRow.parent)
                val addButton = findExactText(settings, "Add +")
                assertTrue("The add action should be prominent", addButton.layoutParams.width >= (140 * activity.resources.displayMetrics.density).toInt())

                // Production refresh() updates page data and re-renders the root immediately after actions.
                renderRoot(root)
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
                renderRoot(root)
                root.setPanel("voice_transcription")
                assertFalse("Refreshing must keep the settings page out of the keyboard area", root.voiceApiKeySettingsPopupShowingForTesting)
                assertTrue("Refreshing must not dismiss the key-entry window", root.voiceApiKeyEntryPopupShowingForTesting)
                assertTrue("Refreshing must not detach the keyboard", root.yamanKeyboardVisibleForTesting)

                val input = checkNotNull(root.voiceApiKeyInputForTesting)
                input.performClick()
                input.requestFocus()
                assertTrue("The voice API-key field should accept Yaman keyboard input", root.voiceApiKeyInputFocused)
                root.handleVoiceApiKeyInput(KeyAction.Text("TEST-"))
                assertEquals("TEST-", input.text.toString())

                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("test voice API key", "VOICE-KEY"))
                checkNotNull(root.voiceApiKeyPasteButtonForTesting).performClick()
                assertEquals("Paste should insert the latest clipboard text", "TEST-VOICE-KEY", input.text.toString())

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

    private fun renderRoot(root: KeyboardRootView) {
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
            voiceTranscriptionProvider = "android",
            voiceGroqApiKeys = emptyList<VoiceTranscriptionApiKeySummary>(),
            voiceGeminiApiKeys = emptyList(),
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
}
