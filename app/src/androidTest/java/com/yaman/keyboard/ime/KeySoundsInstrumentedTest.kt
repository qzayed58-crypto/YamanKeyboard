package com.yaman.keyboard.ime

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeySoundsInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @After
    fun reset() {
        instrumentation.runOnMainSync { KeySounds.release() }
        KeyboardPreferences.set(context, KeySounds.PREFERENCE_KEY, "")
    }

    private fun waitForStream(): Boolean {
        val end = SystemClock.uptimeMillis() + 4_000
        while (KeySounds.lastStreamId == 0 && SystemClock.uptimeMillis() < end) SystemClock.sleep(20)
        return KeySounds.lastStreamId != 0
    }

    @Test(timeout = 120_000L)
    fun everyEffectStartsPlaying() {
        val effects = KeySounds.options.map { it.first }.filterNot {
            it.isEmpty() || it == "speak" || it == "cry" || it == "laugh" || (it.length == 2 && it[0] == 'v')
        }
        val silent = effects.filterNot { sound ->
            instrumentation.runOnMainSync {
                KeySounds.release()
                KeySounds.lastStreamId = 0
                KeySounds.preview(context, sound)
            }
            waitForStream()
        }
        assertEquals(emptyList<String>(), silent)
    }

    @Test(timeout = 60_000L)
    fun savedChoiceSoundsOnKeyTouch() {
        KeyboardPreferences.set(context, KeySounds.PREFERENCE_KEY, "click")
        assertEquals("click", KeyboardPreferences.read(context).keySound)
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            var keyboard: KeyboardView? = null
            scenario.onActivity { activity ->
                keyboard = KeyboardView(activity).apply {
                    layout = KeyboardLayouts.arabic
                    preferences = KeyboardPreferences.read(activity)
                }
                activity.setContentView(keyboard)
            }
            instrumentation.waitForIdleSync()
            SystemClock.sleep(500)
            KeySounds.lastStreamId = 0
            scenario.onActivity {
                val view: View = checkNotNull(keyboard)
                val now = SystemClock.uptimeMillis()
                listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
                    val event = MotionEvent.obtain(now, now, action, view.width / 2f, view.height / 2f, 0)
                    view.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            assertTrue("no stream started", waitForStream())
        } finally {
            scenario.close()
        }
    }
}
