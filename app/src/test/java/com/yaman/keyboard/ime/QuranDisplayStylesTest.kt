package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class QuranDisplayStylesTest {
    @Test fun creamStyleIsTheDefaultAndAllFourStylesAreAvailable() {
        assertEquals(QuranDisplayStyles.CREAM, QuranDisplayStyles.DEFAULT_STYLE)
        assertEquals(QuranDisplayStyles.CREAM, QuranDisplayStyles.normalize(null))
        assertEquals(listOf("blue", "green", "purple", "cream"), QuranDisplayStyles.all.map { it.id })
    }

    @Test fun unknownStoredStyleFallsBackToCreamAndValidStylesArePreserved() {
        assertEquals(QuranDisplayStyles.CREAM, QuranDisplayStyles.normalize("old-style"))
        assertEquals(QuranDisplayStyles.PURPLE, QuranDisplayStyles.normalize(QuranDisplayStyles.PURPLE))
        assertNotEquals(QuranDisplayStyles.CREAM, QuranDisplayStyles.normalize(QuranDisplayStyles.BLUE))
    }
}
