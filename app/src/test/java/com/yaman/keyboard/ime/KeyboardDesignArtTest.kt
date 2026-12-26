package com.yaman.keyboard.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardDesignArtTest {
    @Test fun everyThemeHasConnectedGroupsFontAndArtwork() {
        KeyboardDesignThemes.all.forEach { theme ->
            val art = requireNotNull(KeyboardDesignArt.byId(theme.id)) { "Missing art ${theme.id}" }
            assertEquals(listOf(11, 11, 10), art.rows.map { row -> row.sumOf { it.size } })
            assertEquals(art.arabicFont, KeyboardFonts.normalizeArabic(art.arabicFont))
            val pieces = listOf("bg", "number", "backspace", "symbols", "language", "comma", "space", "harakat", "enter") +
                art.rows.flatMapIndexed { row, groups -> groups.indices.map { "r${row}g$it" } }
            pieces.forEach {
                assertTrue("${theme.id}/$it", File("src/main/assets/designs/${theme.id}/$it.webp").isFile)
            }
        }
    }
}
