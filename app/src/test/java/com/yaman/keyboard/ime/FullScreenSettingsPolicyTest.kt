package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

/** إعدادات التطبيق كاملة الشاشة: الرجوع يخفي لوحة يمان الفعلية أولاً، لا معاينة داخل الشاشة، ثم يرجع في الإعدادات. */
class FullScreenSettingsPolicyTest {
    @Test
    fun backHidesTrialKeyboardFirstThenSettingsPagesThenExits() {
        assertEquals(
            FullScreenSettingsPolicy.Back.HIDE_TRIAL_KEYBOARD,
            FullScreenSettingsPolicy.back(true, "set", "appearance", false),
        )
        assertEquals(
            FullScreenSettingsPolicy.Back.SETTINGS_PAGE,
            FullScreenSettingsPolicy.back(false, "set", "appearance", false),
        )
        assertEquals(
            FullScreenSettingsPolicy.Back.SETTINGS_PAGE,
            FullScreenSettingsPolicy.back(false, "set", null, true),
        )
        assertEquals(
            FullScreenSettingsPolicy.Back.SETTINGS_ROOT,
            FullScreenSettingsPolicy.back(false, "calculator", null, false),
        )
        assertEquals(
            FullScreenSettingsPolicy.Back.EXIT,
            FullScreenSettingsPolicy.back(false, "set", null, false),
        )
    }
}
