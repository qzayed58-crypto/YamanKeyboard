package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardBackgroundRenderingInstrumentedTest {
    @Test(timeout = 30_000L)
    fun selectedPhotoIsDrawnBehindTheKeyboardSuggestionsAndToolbar() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        var photoFile: File? = null
        try {
            scenario.onActivity { activity ->
                val image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.MAGENTA)
                }
                photoFile = File(activity.cacheDir, "keyboard-background-${System.nanoTime()}.png").also { file ->
                    file.outputStream().use { output -> image.compress(Bitmap.CompressFormat.PNG, 100, output) }
                }
                image.recycle()

                val keyboardRoot = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                root = keyboardRoot
                activity.setContentView(keyboardRoot)
                keyboardRoot.render(
                    prefs = KeyboardPreferences(appLanguage = "en", keyboardBackgroundImagePath = photoFile!!.absolutePath),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
                    suggested = listOf("photo"),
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
            }

            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val deadline = SystemClock.uptimeMillis() + 5_000L
            var imageLoaded = false
            while (!imageLoaded && SystemClock.uptimeMillis() < deadline) {
                instrumentation.waitForIdleSync()
                scenario.onActivity { imageLoaded = root?.keyboardBackgroundImageLoadedForTesting == true }
                if (!imageLoaded) SystemClock.sleep(25L)
            }
            assertTrue("The selected photo should decode for display", imageLoaded)

            scenario.onActivity {
                val keyboardRoot = checkNotNull(root)
                assertTrue("The key grid should paint translucent keycaps over the photo", keyboardRoot.photoBackgroundVisibleForTesting)
                val wallpaper = keyboardRoot.background as? LayerDrawable
                assertTrue("The keyboard root should use the selected image as its background layer", wallpaper != null)
                assertTrue("The wallpaper should center-crop without stretching", wallpaper!!.getDrawable(0) is KeyboardWallpaperDrawable)
                assertEquals(Color.MAGENTA, keyboardRoot.keyboardBackgroundBitmapForTesting!!.getPixel(0, 0))
                val suggestionSurface = keyboardRoot.suggestionRowForTesting.background as ColorDrawable
                val toolbarSurface = keyboardRoot.toolbarForTesting.background as ColorDrawable
                assertEquals(204, Color.alpha(suggestionSurface.color))
                assertEquals(204, Color.alpha(toolbarSurface.color))
            }
        } finally {
            runCatching { scenario.close() }
            photoFile?.delete()
        }
    }
}
