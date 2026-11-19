package com.yaman.keyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class TranslationTextChunkerTest {
    @Test fun preservesSpacesAndLineBreaksWhenSplittingLongText() {
        val source = ("هذه جملة طويلة للاختبار مع مسافات. ".repeat(35)) + "\nسطر ثانٍ\r\nوسطر ثالث."
        val chunks = TranslationTextChunker.split(source)
        assertEquals(source, chunks.joinToString("") { it.text + it.separatorAfter })
        assertTrue(chunks.all { it.text.toByteArray(StandardCharsets.UTF_8).size <= 450 })
    }

    @Test fun splitsOnlyAtUnicodeCodePointBoundaries() {
        val source = "🌹عربي".repeat(100)
        val chunks = TranslationTextChunker.split(source)
        assertEquals(source, chunks.joinToString("") { it.text + it.separatorAfter })
        assertTrue(chunks.all { it.text.toByteArray(StandardCharsets.UTF_8).size <= 450 })
        assertTrue(chunks.all { !it.text.contains('\uFFFD') })
    }
}
