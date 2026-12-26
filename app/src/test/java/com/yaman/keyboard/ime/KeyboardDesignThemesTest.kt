package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardDesignThemesTest {
    @Test fun definesAllTwentyFourUniqueDesigns() {
        assertEquals(24, KeyboardDesignThemes.all.size)
        val ids = KeyboardDesignThemes.all.map { it.id }
        assertEquals(24, ids.toSet().size)
        for (i in 1..24) {
            val id = "design_${i.toString().padStart(2, '0')}"
            val theme = KeyboardDesignThemes.byId(id)
            assertNotNull("Missing $id", theme)
            assertTrue("$id must have non-empty Arabic label", theme!!.labelAr.isNotBlank())
            assertTrue("$id must have non-empty English label", theme.labelEn.isNotBlank())
            assertTrue("$id must have letter palette colors", theme.letterPalette.isNotEmpty())
            assertNotNull("$id must specify gradient end", theme.colors.backgroundEnd)
            // Verify per-key cycling never throws
            theme.letterKeyColor(1, 0)
            theme.letterKeyColor(3, 9)
        }
        assertNull(KeyboardDesignThemes.byId("design_99"))
    }

    @Test fun optionsExposeLocalizedLabelsInOrder() {
        val arOptions = KeyboardDesignThemes.options { ar, _ -> ar }
        val enOptions = KeyboardDesignThemes.options { _, en -> en }
        assertEquals(35, arOptions.size)
        assertEquals(35, enOptions.size)
        assertEquals("clean_01", arOptions.first().first)
        assertEquals("design_24", arOptions.last().first)
        assertTrue(arOptions.first { it.first == "design_01" }.second.contains("01"))
        assertTrue(enOptions.last().second.contains("24"))
    }
}
