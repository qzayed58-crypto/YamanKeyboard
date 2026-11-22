package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPreferencesTest {
    @Test fun cleanInstallDefaultsUseTheRequestedKeyboardSettings() {
        val defaults = KeyboardPreferences()
        assertEquals(54, defaults.keyHeight)
        assertEquals(6, defaults.keyGap)
        assertEquals(17, defaults.fontSize)
        assertEquals(300, defaults.fontWeight)
        assertTrue(defaults.sevenSuggestions)
        assertEquals(GoogleSearchUrlPolicy.DEFAULT_URL, defaults.googleSearchUrl)
    }

    @Test fun addingQuranAndNewToolsPreservesAnExistingToolbarOrder() {
        val oldOrder = listOf("clip", "set", "emo", "tr", "mic")
        assertEquals(
            listOf("clip", "set", "quran", "emo", "calculator", "google", "ai", "tr", "mic"),
            normalizeToolbarOrder(oldOrder),
        )
    }

    @Test fun defaultToolbarStartsWithSettingsAndQuran() {
        assertEquals("set", KeyboardPreferences.DEFAULT_TOOLBAR[0])
        assertEquals("quran", KeyboardPreferences.DEFAULT_TOOLBAR[1])
    }

    @Test fun unknownAndDuplicateToolsAreRemoved() {
        assertEquals(
            listOf("set", "quran", "clip", "emo", "calculator", "google", "ai", "tr", "mic"),
            normalizeToolbarOrder(listOf("set", "unknown", "set", "clip", "emo", "tr", "mic")),
        )
    }

    @Test fun googleSearchSitsBetweenCalculatorAndTranslationByDefault() {
        val toolbar = KeyboardPreferences.DEFAULT_TOOLBAR
        assertTrue(toolbar.indexOf("calculator") < toolbar.indexOf("google"))
        assertTrue(toolbar.indexOf("google") < toolbar.indexOf("tr"))
        assertTrue(toolbar.indexOf("google") < toolbar.indexOf("ai"))
        assertTrue(toolbar.indexOf("ai") < toolbar.indexOf("tr"))
    }
}
