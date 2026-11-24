package com.yaman.keyboard.ime

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LetterShortcutPopupInstrumentedTest {
    @Test(timeout = 60_000L)
    fun shortcutEditorTracksSuggestionRowAndStaysOpenWhileTypingUntilCanceled() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        var keyboard: KeyboardView? = null
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                root = view
                activity.setContentView(view)
                renderKeyboard(view, KeyboardPreferences(appLanguage = "en", keyHeight = 54), suggested = listOf("hello", "help"))
                view.post { view.showLetterShortcutPopupForTesting() }
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                val addButton = checkNotNull(findByContentDescription(popup, "Add a phrase"))
                assertTrue("The add-shortcut control should accept a tap", addButton.performClick())
                keyboard = checkNotNull(findKeyboard(view))
                assertTrue("Opening the editor should focus its input", checkNotNull(view.shortcutEditorFieldForTesting).hasFocus())
                assertPopupPositionAboveAnchor(activity, popup, view.suggestionRowForTesting)
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                renderKeyboard(view, KeyboardPreferences(appLanguage = "en", keyHeight = 64), suggested = listOf("hello", "help"))
                view.requestLayout()
                checkNotNull(keyboard).requestLayout()
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                assertPopupPositionAboveAnchor(
                    activity,
                    checkNotNull(view.letterShortcutPopupContentForTesting),
                    view.suggestionRowForTesting,
                )
            }
            instrumentation.waitForIdleSync()

            tapFirstKeyboardLetter(instrumentation, checkNotNull(keyboard))
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                assertEquals("q│", checkNotNull(view.shortcutEditorFieldForTesting).text.toString())
                assertTrue("Typing on Yaman's keyboard must keep the editor open", view.letterShortcutEditorOpen)
                assertPopupPositionAboveAnchor(
                    activity,
                    checkNotNull(view.letterShortcutPopupContentForTesting),
                    view.suggestionRowForTesting,
                )
                assertTrue(checkNotNull(findByText(checkNotNull(view.letterShortcutPopupContentForTesting), "Cancel")).performClick())
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertFalse(checkNotNull(root).letterShortcutEditorOpen)
                assertNull(checkNotNull(root).letterShortcutPopupContentForTesting)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun suggestionsAndClipboardFillTheEditorAndMixedUnicodeCanBeSaved() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        val clipboardText = "مرحباً hello 世界 🌍 👩🏽‍💻 #١ ${System.currentTimeMillis()}"
        val clipRows = listOf(clipboardText to false)
        val observedActions = mutableListOf<String>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        observedActions += action
                        if (action == "clip_paste") {
                            val text = clipRows.getOrNull(value.toIntOrNull() ?: -1)?.first
                            if (text != null && root?.appendClipboardTextToShortcutEditor(text) == true) {
                                root?.setPanel(null)
                            }
                        }
                    }
                })
                root = view
                activity.setContentView(view)
                renderKeyboard(
                    view,
                    KeyboardPreferences(appLanguage = "en", keyHeight = 54),
                    suggested = listOf("Quick", "Question", "Quite"),
                    clipItems = clipRows,
                )
                view.post { view.showLetterShortcutPopupForTesting() }
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                assertTrue(checkNotNull(findByContentDescription(popup, "Add a phrase")).performClick())
                val suggestion = checkNotNull(findByText(view, "Quick"))
                assertTrue("Tapping a suggestion should be accepted", suggestion.performClick())
                assertEquals("Quick │", checkNotNull(view.shortcutEditorFieldForTesting).text.toString())
                assertTrue("Choosing a suggestion must not dismiss the editor", view.letterShortcutEditorOpen)
                view.setPanel("clip")
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                assertTrue("The editor must stay open in the clipboard panel", view.letterShortcutEditorOpen)
                assertEquals(View.GONE, view.suggestionRowForTesting.visibility)
                assertEquals(View.VISIBLE, view.toolbarForTesting.visibility)
                assertPopupPositionAboveAnchor(activity, popup, view.toolbarForTesting)

                val clipItem = checkNotNull(findByText(view, clipboardText))
                assertTrue("Clipboard item should be selectable", clipItem.performClick())
                assertTrue("Clipboard paste should use the shortcut-editor route", "clip_paste" in observedActions)
                assertEquals("Quick $clipboardText│", checkNotNull(view.shortcutEditorFieldForTesting).text.toString())
                assertTrue("Pasting must keep the editor open", view.letterShortcutEditorOpen)
                assertNull("Clipboard paste returns to the keyboard", view.selectedPanelForTesting)
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                assertEquals(View.VISIBLE, view.suggestionRowForTesting.visibility)
                assertPopupPositionAboveAnchor(activity, popup, view.suggestionRowForTesting)

                val save = checkNotNull(findByText(popup, "Save"))
                assertTrue("Save should be available after mixed-Unicode input", save.performClick())
                assertFalse("Successful save closes the editor", view.letterShortcutEditorOpen)
                assertNull(view.letterShortcutPopupContentForTesting)
                assertTrue(
                    "The exact mixed-language phrase should be stored for the shortcut",
                    LetterShortcutStore(activity).customPhrases("en", "h").contains("Quick $clipboardText"),
                )
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    private fun renderKeyboard(
        view: KeyboardRootView,
        prefs: KeyboardPreferences,
        suggested: List<String> = emptyList(),
        clipItems: List<Pair<String, Boolean>> = emptyList(),
    ) {
        view.render(
            prefs = prefs,
            layout = KeyboardLayouts.english,
            shift = ShiftState.OFF,
            enterLabel = "Enter",
            lang = Lang.EN,
            suggested = suggested,
            clipItems = clipItems,
            recentItems = emptyList(),
            quranHistoryItems = emptyList(),
            draft = "",
            selectionStart = 0,
            selectionEnd = 0,
            translateStatus = "",
            listening = false,
            listeningTarget = "host",
        )
    }

    private fun tapFirstKeyboardLetter(instrumentation: android.app.Instrumentation, keyboard: KeyboardView) {
        val location = IntArray(2)
        keyboard.getLocationOnScreen(location)
        val x = location[0] + keyboard.width * 0.06f
        val y = location[1] + keyboard.height / 6f
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val up = MotionEvent.obtain(downTime, downTime + 60, MotionEvent.ACTION_UP, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        try {
            instrumentation.sendPointerSync(down)
            instrumentation.sendPointerSync(up)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun assertPopupPositionAboveAnchor(
        activity: GoogleSearchTestHostActivity,
        popup: View,
        anchor: View,
    ) {
        val popupLocation = IntArray(2)
        popup.getLocationOnScreen(popupLocation)
        val anchorLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        val expectedGap = (6f * activity.resources.displayMetrics.density + 0.5f).toInt()
        val actualGap = anchorLocation[1] - (popupLocation[1] + popup.height)
        assertEquals("The editor bottom should stay just above the current keyboard row", expectedGap, actualGap)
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

    private fun findByText(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findByText(view.getChildAt(index), text)?.let { return it }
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
