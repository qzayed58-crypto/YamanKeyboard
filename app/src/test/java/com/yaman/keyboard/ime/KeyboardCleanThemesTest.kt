package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardCleanThemesTest {
    @Test
    fun elevenCleanThemesWithNavyNightAsDefault() {
        assertEquals((1..11).map { "clean_%02d".format(it) }, KeyboardDesignThemes.clean.map { it.id })
        assertEquals("ليل الكحلي", KeyboardDesignThemes.byId(KeyboardPreferences.DEFAULT_THEME)?.labelAr)
        KeyboardDesignThemes.clean.forEach {
            assertNotNull(KeyboardDesignThemes.byId(it.id))
            // بلا رسوم: كل اللغات تُرسم مفاتيح مستقلة بالطريقة نفسها.
            assertNull(KeyboardDesignArt.byId(it.id))
            assertEquals(5, it.letterPalette.size)
        }
    }
}
