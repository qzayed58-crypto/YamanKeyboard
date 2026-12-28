package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.util.Base64
import android.view.Gravity
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** Temporary: a picture of the real keyboard frame. Removed before merging. */
@RunWith(AndroidJUnit4::class)
class AssistantProbeInstrumentedTest {
    @Test(timeout = 100_000L) fun toolbar() = shoot("toolbar", null)

    @Test(timeout = 100_000L) fun gemini() = shoot("gemini", SmartAssistant.GEMINI)

    @Test(timeout = 100_000L) fun chatgpt() = shoot("chatgpt", SmartAssistant.CHATGPT)

    private fun shoot(name: String, assistant: SmartAssistant?) {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var keyboard: KeyboardRootView? = null
        var picture = ""
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                keyboard = root
                val frame = FrameLayout(activity)
                frame.addView(root, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
                activity.setContentView(frame)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "ar"),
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
                )
                if (assistant != null) {
                    root.setGoogleSearchMode(true, assistant)
                    root.setPanel("google")
                    root.setGoogleSearchQuery("ما هي عاصمة اليمن؟")
                    root.submitGoogleSearch()
                }
            }
            Thread.sleep(if (assistant == null) 3_000L else 30_000L)
            val screen: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            scenario.onActivity {
                val root = keyboard!!
                val at = IntArray(2)
                root.getLocationOnScreen(at)
                val top = at[1].coerceIn(0, screen.height - 1)
                val cut = Bitmap.createBitmap(screen, 0, top, screen.width, root.height.coerceIn(1, screen.height - top))
                val small = Bitmap.createScaledBitmap(cut, 300, 300 * cut.height / cut.width, true)
                val bytes = ByteArrayOutputStream()
                small.compress(Bitmap.CompressFormat.JPEG, 55, bytes)
                picture = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
            }
        } finally {
            runCatching { scenario.close() }
        }
        fail("SHOT $name $picture ENDSHOT")
    }
}
