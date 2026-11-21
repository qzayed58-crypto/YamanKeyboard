package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPanelScrollPositionStateTest {
    @Test
    fun scrollOffsetsAreKeptPerSettingsPage() {
        val state = SettingsPanelScrollPositionState()

        state.remember("root", 418)
        state.remember("letters|font_size", 172)

        assertEquals(418, state.scrollY("root"))
        assertEquals(172, state.scrollY("letters|font_size"))
        assertEquals(0, state.scrollY("languages"))
    }

    @Test
    fun negativeScrollOffsetsAreClampedToTop() {
        val state = SettingsPanelScrollPositionState()

        state.remember("root", -7)

        assertEquals(0, state.scrollY("root"))
    }
}
