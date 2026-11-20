package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPreferencesTest {
    @Test fun addingQuranPreservesAnExistingToolbarOrderAndPlacesItBySettings() {
        val oldOrder = listOf("clip", "set", "emo", "tr", "mic")
        assertEquals(
            listOf("clip", "set", "quran", "emo", "tr", "mic"),
            normalizeToolbarOrder(oldOrder),
        )
    }

    @Test fun defaultToolbarStartsWithSettingsAndQuran() {
        assertEquals("set", KeyboardPreferences.DEFAULT_TOOLBAR[0])
        assertEquals("quran", KeyboardPreferences.DEFAULT_TOOLBAR[1])
    }

    @Test fun unknownAndDuplicateToolsAreRemoved() {
        assertEquals(
            listOf("set", "quran", "clip", "emo", "tr", "mic"),
            normalizeToolbarOrder(listOf("set", "unknown", "set", "clip", "emo", "tr", "mic")),
        )
    }
}
