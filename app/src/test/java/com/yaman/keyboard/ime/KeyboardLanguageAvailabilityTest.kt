package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardLanguageAvailabilityTest {
    @Test
    fun allSupportedLanguagesAreAvailableWithoutInstallationState() {
        val expectedLanguageIds = listOf("en", "ar", "tr", "id", "zh", "ko", "ja", "fr", "es")

        assertEquals(expectedLanguageIds, KeyboardLanguageAvailability.availableLanguageIds())
        assertEquals(expectedLanguageIds, Lang.builtInLanguageIds)

        KeyboardLanguageAvailability.invalidate()

        assertEquals(expectedLanguageIds, KeyboardLanguageAvailability.availableLanguageIds())
    }
}
