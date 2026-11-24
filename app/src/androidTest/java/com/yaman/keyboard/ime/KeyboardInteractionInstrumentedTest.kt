package com.yaman.keyboard.ime

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class KeyboardInteractionInstrumentedTest {
    @Test(timeout = 60_000L)
    fun tapsDispatchEveryEnglishArabicAndSymbolKey() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val delivered = mutableListOf<KeyAction>()
        var keyboard: KeyboardView? = null
        try {
            scenario.onActivity { activity ->
                val view = KeyboardView(activity).apply {
                    listener = object : KeyboardView.Listener {
                        override fun onKey(action: KeyAction) { delivered += action }
                        override fun onKeyLongPress(action: KeyAction, behavior: KeyLongPressAction) = Unit
                        override fun onLetterLongPress(letter: String, variants: List<String>, centerXInWindow: Int, topInWindow: Int) = Unit
                    }
                    layout = KeyboardLayouts.english
                }
                keyboard = view
                activity.setContentView(view)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val view = checkNotNull(keyboard)
                val prefs = KeyboardPreferences()
                val layouts = listOf(
                    KeyboardLayouts.english,
                    KeyboardLayouts.arabic,
                    KeyboardLayouts.symbolsFor(Lang.EN, page = 0, shifted = false),
                    KeyboardLayouts.symbolsFor(Lang.EN, page = 0, shifted = true),
                    KeyboardLayouts.symbolsFor(Lang.EN, page = 1, shifted = false),
                    KeyboardLayouts.symbolsFor(Lang.EN, page = 1, shifted = true),
                    KeyboardLayouts.symbolsFor(Lang.AR, page = 0, shifted = false),
                    KeyboardLayouts.symbolsFor(Lang.AR, page = 0, shifted = true),
                    KeyboardLayouts.symbolsFor(Lang.AR, page = 1, shifted = false),
                    KeyboardLayouts.symbolsFor(Lang.AR, page = 1, shifted = true),
                )
                val density = activity.resources.displayMetrics.density
                val padding = 4f * density
                val gap = prefs.keyGap * density
                val keyHeight = prefs.keyHeight * density
                val width = activity.resources.displayMetrics.widthPixels

                layouts.forEach { layout ->
                    view.preferences = prefs
                    view.layout = layout
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.AT_MOST),
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                    val eventStart = delivered.size
                    layout.rows.forEachIndexed { rowIndex, row ->
                        val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
                        val available = view.width - 2f * padding - gap * (row.size - 1)
                        var x = padding
                        val y = padding + rowIndex * (keyHeight + gap) + keyHeight / 2f
                        row.forEach { key ->
                            val keyWidth = available * key.weight / totalWeight
                            tap(view, x + keyWidth / 2f, y)
                            x += keyWidth + gap
                        }
                    }
                    assertEquals(
                        "Every visible key should dispatch exactly its configured action on ${layout.id}",
                        layout.rows.flatten().map { it.action },
                        delivered.drop(eventStart),
                    )
                }
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun selectingHarakatInsertsChosenMarkAndOtherKeyboardTapOnlyDismissesIt() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val delivered = mutableListOf<KeyAction>()
        var dismissCount = 0
        lateinit var keyboard: KeyboardView
        try {
            scenario.onActivity { activity ->
                keyboard = KeyboardView(activity).apply {
                    listener = object : KeyboardView.Listener {
                        override fun onKey(action: KeyAction) { delivered += action }
                        override fun onKeyLongPress(action: KeyAction, behavior: KeyLongPressAction) = Unit
                        override fun onLetterLongPress(letter: String, variants: List<String>, centerXInWindow: Int, topInWindow: Int) = Unit
                        override fun onHarakatDismissed() {
                            dismissCount++
                            keyboard.harakatPopupVisible = false
                        }
                    }
                    layout = KeyboardLayouts.arabic
                    harakatPopupVisible = true
                }
                activity.setContentView(keyboard)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val prefs = KeyboardPreferences()
                val width = activity.resources.displayMetrics.widthPixels
                keyboard.preferences = prefs
                keyboard.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.AT_MOST),
                )
                keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)

                val markCell = checkNotNull(keyboard.harakatCellCenterForTesting(rowIndex = 1, markIndex = 3))
                tap(keyboard, markCell.first, markCell.second)
                assertEquals("Tapping a diacritic cell inserts its selected mark", listOf(KeyAction.Text("\u0651\u064B")), delivered)
                assertEquals("Choosing a mark is not a dismissal-only tap", 0, dismissCount)
                assertTrue("The palette should be hidden", !keyboard.harakatPopupVisible)

                keyboard.harakatPopupVisible = true
                val density = activity.resources.displayMetrics.density
                val topDigitCenterY = 4f * density + prefs.keyHeight * density / 2f
                tap(keyboard, width * 0.05f, topDigitCenterY)
                assertEquals("Tapping another keyboard key only dismisses the palette", 1, dismissCount)
                assertEquals("The underlying key must not receive the dismissing tap", listOf(KeyAction.Text("\u0651\u064B")), delivered)
                assertTrue("The palette should remain hidden", !keyboard.harakatPopupVisible)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun tappingHarakatCellThroughRootInsertsMarkAndClosesPalette() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val delivered = mutableListOf<KeyAction>()
        val uiActions = mutableListOf<Pair<String, String>>()
        lateinit var root: KeyboardRootView
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) { delivered += action }
                    override fun onUiAction(action: String, value: String) { uiActions += action to value }
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en"),
                    layout = KeyboardLayouts.arabic,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.AR,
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
                    harakatPopupOpen = true,
                )
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val keyboard = root.keyboardForTesting
                val cell = checkNotNull(keyboard.harakatCellCenterForTesting(rowIndex = 2, markIndex = 0))
                val rootLocation = IntArray(2)
                val keyboardLocation = IntArray(2)
                root.getLocationOnScreen(rootLocation)
                keyboard.getLocationOnScreen(keyboardLocation)
                val x = keyboardLocation[0] - rootLocation[0] + cell.first
                val y = keyboardLocation[1] - rootLocation[1] + cell.second
                tap(root, x, y)

                assertEquals("The root must route a palette-cell tap to its mark", listOf(KeyAction.Text("\u0651\u064E")), delivered)
                assertTrue("The palette should close after selection", !keyboard.harakatPopupVisible)
                assertTrue("Selecting a mark should not be treated as a blank dismissal", uiActions.isEmpty())
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun tappingToolbarWhileHarakatPaletteIsOpenOnlyDismissesIt() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val uiActions = mutableListOf<Pair<String, String>>()
        lateinit var root: KeyboardRootView
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) { uiActions += action to value }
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
                    harakatPopupOpen = true,
                )
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val toolbar = root.toolbarForTesting
                assertTrue("The toolbar should be visible", toolbar.visibility == View.VISIBLE)
                assertTrue("The toolbar should have an actionable child", toolbar.childCount > 0)
                val target = toolbar.getChildAt(0)
                val rootLocation = IntArray(2)
                val targetLocation = IntArray(2)
                root.getLocationOnScreen(rootLocation)
                target.getLocationOnScreen(targetLocation)
                uiActions.clear()
                val x = targetLocation[0] - rootLocation[0] + target.width / 2f
                val y = targetLocation[1] - rootLocation[1] + target.height / 2f
                val downTime = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
                val up = MotionEvent.obtain(downTime, downTime + 1, MotionEvent.ACTION_UP, x, y, 0)
                try {
                    assertTrue(root.dispatchTouchEvent(down))
                    assertTrue(root.dispatchTouchEvent(up))
                } finally {
                    down.recycle()
                    up.recycle()
                }
            }
            assertEquals("The first toolbar tap should only dismiss the palette", listOf("dismiss_harakat" to ""), uiActions)
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun longPressingAlifMaqsuraOffersOnlyHamzaOnYeh() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val callback = CountDownLatch(1)
        val captured = mutableListOf<String>()
        var keyboard: KeyboardView? = null
        try {
            scenario.onActivity { activity ->
                val view = KeyboardView(activity).apply {
                    listener = object : KeyboardView.Listener {
                        override fun onKey(action: KeyAction) = Unit
                        override fun onKeyLongPress(action: KeyAction, behavior: KeyLongPressAction) = Unit
                        override fun onLetterLongPress(
                            letter: String,
                            variants: List<String>,
                            centerXInWindow: Int,
                            topInWindow: Int,
                        ) {
                            if (letter == "ى") {
                                captured += variants
                                callback.countDown()
                            }
                        }
                    }
                    layout = KeyboardLayouts.arabic
                }
                keyboard = view
                activity.setContentView(view)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            var touchX = 0f
            var touchY = 0f
            scenario.onActivity { activity ->
                val view = checkNotNull(keyboard)
                val prefs = KeyboardPreferences()
                view.preferences = prefs
                val density = activity.resources.displayMetrics.density
                val padding = 4f * density
                val gap = prefs.keyGap * density
                val keyHeight = prefs.keyHeight * density
                val width = activity.resources.displayMetrics.widthPixels
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                val row = KeyboardLayouts.arabic.rows[3]
                val targetIndex = row.indexOfFirst { (it.action as? KeyAction.Text)?.text == "ى" }
                assertTrue("The Arabic bottom row should contain ى", targetIndex >= 0)
                val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
                val available = view.width - 2f * padding - gap * (row.size - 1)
                var left = padding
                row.take(targetIndex).forEach { key ->
                    left += available * key.weight / totalWeight + gap
                }
                val target = row[targetIndex]
                val targetWidth = available * target.weight / totalWeight
                touchX = left + targetWidth / 2f
                touchY = padding + 3 * (keyHeight + gap) + keyHeight / 2f
            }

            val view = checkNotNull(keyboard)
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, touchX, touchY, 0)
            try {
                InstrumentationRegistry.getInstrumentation().runOnMainSync { view.onTouchEvent(down) }
                assertTrue("Long-press callback should arrive", callback.await(10, TimeUnit.SECONDS))
            } finally {
                val up = MotionEvent.obtain(
                    downTime,
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_UP,
                    touchX,
                    touchY,
                    0,
                )
                try {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync { view.onTouchEvent(up) }
                } finally {
                    down.recycle()
                    up.recycle()
                }
            }
            assertEquals(listOf("ئ"), captured)
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun tappingAnEmojiCellDispatchesAnInsertionAction() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val actions = mutableListOf<Pair<String, String>>()
        var root: KeyboardRootView? = null
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) { actions += action to value }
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
                view.setPanel("emo")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val emojiCell = checkNotNull(findEmojiCell(checkNotNull(root)))
                actions.clear()
                assertTrue("The emoji cell should accept a tap", emojiCell.performClick())
            }
            assertEquals(1, actions.size)
            assertTrue(actions.single().first in setOf("emoji_insert", "emoji_pair"))
            assertTrue("The selected emoji payload should not be empty", actions.single().second.isNotEmpty())
        } finally {
            runCatching { scenario.close() }
        }
    }

    private fun tap(view: View, x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 1, MotionEvent.ACTION_UP, x, y, 0)
        try {
            assertTrue(view.dispatchTouchEvent(down))
            assertTrue(view.dispatchTouchEvent(up))
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun findEmojiCell(view: View): TextView? {
        if (view is TextView && view.isClickable && view.parent is GridLayout) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findEmojiCell(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }
}
