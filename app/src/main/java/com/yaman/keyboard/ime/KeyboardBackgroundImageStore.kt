package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Stores a private device-local copy so the background survives picker-grant changes and is never synced. */
internal object KeyboardBackgroundImageStore {
    private const val MAX_IMPORT_BYTES = 32L * 1024L * 1024L
    private const val MAX_DECODE_DIMENSION = 1600
    private const val DIRECTORY_NAME = "keyboard-background"

    fun copyFromUri(context: Context, uri: Uri): String {
        val directory = File(context.filesDir, DIRECTORY_NAME)
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create image storage.")
        val suffix = System.nanoTime().toString()
        val temporary = File(directory, ".background-$suffix.tmp")
        val destination = File(directory, "background-$suffix.img")
        try {
            val source = context.contentResolver.openInputStream(uri)
                ?: throw IOException("The selected image could not be opened.")
            var copiedBytes = 0L
            source.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        copiedBytes += count
                        if (copiedBytes > MAX_IMPORT_BYTES) throw IOException("The selected image is too large.")
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (copiedBytes == 0L || !isDecodable(temporary.absolutePath)) {
                throw IOException("The selected file is not a supported image.")
            }
            if (!temporary.renameTo(destination)) throw IOException("Could not save the selected image.")

            val oldPath = KeyboardPreferences.read(context).keyboardBackgroundImagePath
            KeyboardPreferences.set(context, KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH, destination.absolutePath)
            deletePrivateImage(context, oldPath)
            return destination.absolutePath
        } catch (error: Exception) {
            temporary.delete()
            destination.delete()
            throw error
        }
    }

    fun clear(context: Context) {
        val oldPath = KeyboardPreferences.read(context).keyboardBackgroundImagePath
        KeyboardPreferences.set(context, KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH, "")
        deletePrivateImage(context, oldPath)
    }

    fun decodeForDisplay(path: String): Bitmap? = runCatching {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_DECODE_DIMENSION ||
            bounds.outHeight / sampleSize > MAX_DECODE_DIMENSION
        ) {
            sampleSize *= 2
        }
        BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        )
    }.getOrNull()

    private fun isDecodable(path: String): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private fun deletePrivateImage(context: Context, path: String) {
        if (path.isBlank()) return
        runCatching {
            val directory = File(context.filesDir, DIRECTORY_NAME).canonicalFile
            val candidate = File(path).canonicalFile
            if (candidate.parentFile == directory) candidate.delete()
        }
    }
}
