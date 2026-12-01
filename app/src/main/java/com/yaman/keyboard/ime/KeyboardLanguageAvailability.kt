package com.yaman.keyboard.ime

import android.content.Context

/** Avoids repeating pack-file metadata checks on every keyboard refresh. */
internal class KeyboardLanguageAvailabilityCache {
    private var directoryKey: String? = null
    private var cachedIds: List<String>? = null

    @Synchronized
    fun get(directory: String, load: () -> List<String>): List<String> {
        if (directoryKey == directory) cachedIds?.let { return it }
        val loaded = load().toList()
        directoryKey = directory
        cachedIds = loaded
        return loaded
    }

    @Synchronized
    fun invalidate() {
        directoryKey = null
        cachedIds = null
    }
}

internal object KeyboardLanguageAvailability {
    private val cache = KeyboardLanguageAvailabilityCache()

    fun installedLanguageIds(context: Context): List<String> {
        val appContext = context.applicationContext
        return cache.get(appContext.filesDir.absolutePath) {
            IndonesianLanguagePackManager.availableLanguageIds(appContext)
        }
    }

    fun invalidate() = cache.invalidate()
}
