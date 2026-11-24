package com.yaman.keyboard.ime

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LetterShortcutPopupInstrumentedTest {
    @Test(timeout = 60_000L)
    fun tappingShortcutEditorMovesItAboveKeyboardAndAcceptsTyping() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                root = view
                activity.setContentView(view)
                view.render(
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
                view.post { view.showLetterShortcutPopupForTesting() }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity {
                val popup = checkNotNull(checkNotNull(root).letterShortcutPopupContentForTesting)
                val addButton = checkNotNull(findByContentDescription(popup, "Add a phrase"))
                assertTrue("The add-shortcut control should accept a tap", addButton.performClick())
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                val input = checkNotNull(view.shortcutEditorFieldForTesting)
                assertTrue("The shortcut input should accept a tap", input.performClick())
                assertTrue("The tapped input should own the cursor focus", input.hasFocus())

                val keyboard = checkNotNull(findKeyboard(view))
                checkNotNull(keyboard.listener).onKey(KeyAction.Text("x"))
                assertEquals("x│", input.text.toString())

                val popupLocation = IntArray(2)
                popup.getLocationOnScreen(popupLocation)
                val keyboardLocation = IntArray(2)
                keyboard.getLocationOnScreen(keyboardLocation)
                val thirdHeight = activity.resources.displayMetrics.heightPixels / 3
                assertTrue(
                    "The popup should be wholly within the upper third of the screen",
                    popupLocation[1] >= 0 && popupLocation[1] + popup.height <= thirdHeight,
                )
                assertTrue(
                    "The popup should not cover the keyboard",
                    popupLocation[1] + popup.height <= keyboardLocation[1],
                )
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    private fun findByContentDescription(view: View, description: String): View? {
        if (view.contentDescription == description) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findByContentDescription(view.getChildAt(index), description)?.let { return it }
            }
        }
        return null
    }

    private fun findKeyboard(view: View): KeyboardView? {
        if (view is KeyboardView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findKeyboard(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }
}
