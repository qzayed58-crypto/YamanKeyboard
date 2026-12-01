package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardLanguageAvailabilityCacheTest {
    @Test
    fun cachedAvailabilityIsReusedUntilInvalidatedOrDirectoryChanges() {
        val cache = KeyboardLanguageAvailabilityCache()
        var loads = 0

        val initial = cache.get("/app/files") { loads++; listOf("en", "ar", "tr") }
        val repeated = cache.get("/app/files") { loads++; listOf("en", "ar") }
        cache.invalidate()
        val afterInvalidation = cache.get("/app/files") { loads++; listOf("en", "ar") }
        val differentDirectory = cache.get("/other/files") { loads++; listOf("en", "ar", "es") }

        assertEquals(listOf("en", "ar", "tr"), initial)
        assertEquals(initial, repeated)
        assertEquals(listOf("en", "ar"), afterInvalidation)
        assertEquals(listOf("en", "ar", "es"), differentDirectory)
        assertEquals(3, loads)
    }
}
