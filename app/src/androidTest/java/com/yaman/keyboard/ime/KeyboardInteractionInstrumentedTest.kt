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
    fun longPressingAlifMaqsuraOffersItsBaseAndHamzaOnYehOnce() {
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
            assertEquals(listOf("ى", "ئ"), captured)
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

    private fun tap(view: KeyboardView, x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 1, MotionEvent.ACTION_UP, x, y, 0)
        try {
            assertTrue(view.onTouchEvent(down))
            assertTrue(view.onTouchEvent(up))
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
