package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardBackgroundImageStoreInstrumentedTest {
    @Test(timeout = 30_000L)
    fun selectedImageIsCopiedPersistedLocallyAndRemovedWithoutSyncing() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var sourceFile: File? = null
        var copiedPath: String? = null
        try {
            scenario.onActivity { activity ->
                val previousPath = KeyboardPreferences.read(activity).keyboardBackgroundImagePath
                KeyboardPreferences.set(activity, KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH, "")
                try {
                    val image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                    sourceFile = File(activity.cacheDir, "keyboard-background-source-${System.nanoTime()}.png").also { file ->
                        file.outputStream().use { output -> image.compress(Bitmap.CompressFormat.PNG, 100, output) }
                    }
                    image.recycle()

                    val savedPath = KeyboardBackgroundImageStore.copyFromUri(activity, Uri.fromFile(sourceFile!!))
                    copiedPath = savedPath
                    assertTrue("The selected image should be copied into private storage", File(savedPath).isFile)
                    assertEquals(savedPath, KeyboardPreferences.read(activity).keyboardBackgroundImagePath)
                    assertFalse(
                        "The selected image path must not be included in sync",
                        ImeSyncPolicy.isSyncablePreference(KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH),
                    )

                    KeyboardBackgroundImageStore.clear(activity)
                    assertEquals("", KeyboardPreferences.read(activity).keyboardBackgroundImagePath)
                    assertFalse("Removing the background should delete the private copy", File(savedPath).exists())
                } finally {
                    copiedPath?.let { File(it).delete() }
                    KeyboardPreferences.set(activity, KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH, previousPath)
                }
            }
        } finally {
            runCatching { scenario.close() }
            sourceFile?.delete()
        }
    }
}
