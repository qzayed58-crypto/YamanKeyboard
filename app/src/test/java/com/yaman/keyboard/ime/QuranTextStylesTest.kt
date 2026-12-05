package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranTextStylesTest {
    @Test fun currentPublishedUthmaniScriptIsTheDefault() {
        assertEquals("uthmani", QuranTextStyles.DEFAULT_STYLE)
        assertEquals(QuranTextStyles.UTHMANI, QuranTextStyles.normalize(null))
        assertEquals(QuranTextStyles.UTHMANI, QuranTextStyles.normalize("unknown"))
    }

    @Test fun modernSpellingIsTheOnlyAlternateOption() {
        assertEquals("simple", QuranTextStyles.normalize(QuranTextStyles.SIMPLE))
        assertTrue(QuranTextStyles.isSimple(QuranTextStyles.SIMPLE))
        assertFalse(QuranTextStyles.isSimple(QuranTextStyles.UTHMANI))
    }
}
