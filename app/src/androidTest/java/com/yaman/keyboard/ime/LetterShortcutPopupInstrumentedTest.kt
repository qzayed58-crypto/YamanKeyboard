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
    fun shortcutEditorStaysFocusedAtFortyTwoPercentAndAcceptsKeyboardTypingUntilCanceled() {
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
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                val popup = checkNotNull(checkNotNull(root).letterShortcutPopupContentForTesting)
                val addButton = checkNotNull(findByContentDescription(popup, "Add a phrase"))
                assertTrue("The add-shortcut control should accept a tap", addButton.performClick())
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val view = checkNotNull(root)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                val input = checkNotNull(view.shortcutEditorFieldForTesting)
                assertTrue("Opening the editor should focus its input", input.hasFocus())
                assertTrue("The popup should show the focused input prompt", input.text.toString().contains("Type a phrase"))

                keyboard = checkNotNull(findKeyboard(view))
                assertPopupPositionAndKeyboardClearance(activity, popup, checkNotNull(keyboard))
            }

            tapFirstKeyboardLetter(instrumentation, checkNotNull(keyboard))
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                val view = checkNotNull(root)
                val input = checkNotNull(view.shortcutEditorFieldForTesting)
                assertEquals("q│", input.text.toString())
                assertTrue("Typing on Yaman's keyboard must keep the editor open", view.letterShortcutEditorOpen)
                val popup = checkNotNull(view.letterShortcutPopupContentForTesting)
                assertPopupPositionAndKeyboardClearance(it, popup, checkNotNull(keyboard))

                val cancel = checkNotNull(findByText(popup, "Cancel"))
                assertTrue("Cancel should remain available while editing", cancel.performClick())
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                val view = checkNotNull(root)
                assertFalse("Cancel should close the shortcut editor", view.letterShortcutEditorOpen)
                assertNull("Cancel should dismiss the shortcut popup", view.letterShortcutPopupContentForTesting)
            }
        } finally {
            runCatching { scenario.close() }
        }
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

    private fun assertPopupPositionAndKeyboardClearance(
        activity: GoogleSearchTestHostActivity,
        popup: View,
        keyboard: KeyboardView,
    ) {
        val popupLocation = IntArray(2)
        popup.getLocationOnScreen(popupLocation)
        val keyboardLocation = IntArray(2)
        keyboard.getLocationOnScreen(keyboardLocation)
        val screenHeight = activity.resources.displayMetrics.heightPixels
        val popupTopFraction = popupLocation[1].toFloat() / screenHeight
        assertTrue(
            "The editor should sit slightly above screen center (40–45% from the top); got $popupTopFraction",
            popupTopFraction in 0.40f..0.45f,
        )
        assertTrue(
            "The popup should not cover the keyboard",
            popupLocation[1] + popup.height <= keyboardLocation[1],
        )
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
