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
    fun voiceSettingsAndKeyEntryStayAboveUsableKeyboardAcrossRefreshes() {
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
                assertTrue("Opening voice settings must leave Yaman's keyboard available", root.yamanKeyboardVisibleForTesting)
                assertTrue("Voice settings should remain open after the action refresh", root.voiceApiKeySettingsPopupShowingForTesting)
                assertAboveKeyboard(root, checkNotNull(root.voiceApiKeySettingsContentForTesting), "voice settings")

                // Production refresh() updates popup data and re-renders the root immediately after actions.
                renderRoot(root)
                root.setPanel("voice_transcription")
                assertTrue("Refreshing the settings must not dismiss the voice options", root.voiceApiKeySettingsPopupShowingForTesting)
                assertTrue("Refreshing must not detach the keyboard", root.yamanKeyboardVisibleForTesting)

                findExactText(checkNotNull(root.voiceApiKeySettingsContentForTesting) as ViewGroup, "Add +")
                    .performClick()
                assertTrue("Voice settings must stay attached behind key entry", root.voiceApiKeySettingsPopupShowingForTesting)
                assertEquals("The settings content should be hidden without dismissing its focused window", View.INVISIBLE,
                    checkNotNull(root.voiceApiKeySettingsContentForTesting).visibility)
                assertTrue("The key-entry popup should stay open above the keyboard", root.voiceApiKeyEntryPopupShowingForTesting)
                assertFalse("Key entry must not take focus away from Yaman's keyboard", root.voiceApiKeyEntryFocusableForTesting)
                assertTrue("Yaman's keyboard must remain visible while entering a key", root.yamanKeyboardVisibleForTesting)
                assertAboveKeyboard(root, checkNotNull(root.voiceApiKeyEntryContentForTesting), "voice key entry")

                // Exercise the production refresh path while both popup windows are active.
                renderRoot(root)
                root.setPanel("voice_transcription")
                assertTrue("Refreshing must not dismiss the settings window underneath", root.voiceApiKeySettingsPopupShowingForTesting)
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
                assertTrue("Saving a key should restore the voice options", root.voiceApiKeySettingsPopupShowingForTesting)
                assertEquals("The voice settings should be visible again after entry", View.VISIBLE,
                    checkNotNull(root.voiceApiKeySettingsContentForTesting).visibility)
                assertTrue("The keyboard should remain available after saving", root.yamanKeyboardVisibleForTesting)
                findExactText(checkNotNull(root.voiceApiKeySettingsContentForTesting) as ViewGroup, "×")
                    .performClick()
                assertFalse("Closing voice options should dismiss the settings popup", root.voiceApiKeySettingsPopupShowingForTesting)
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
        assertTrue(
            "$label must sit completely above the keyboard (popup bottom=${location[1] + popup.height}, keyboard top=${root.yamanKeyboardTopOnScreenForTesting})",
            location[1] + popup.height <= root.yamanKeyboardTopOnScreenForTesting,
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
