package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicDialectWordSourceTest {
    @Test fun parserKeepsOnlyUniqueStandaloneArabicWords() {
        val words = ArabicDialectWordSource.parseWords(
            "وش\nالجو اليوم جميل\nhello\nمدرسة123\nوش\nأبشر\n\nالزحمة\n",
        )

        assertEquals(listOf("وش", "أبشر", "الزحمة"), words)
    }

    @Test fun aMissingCacheOrAnOlderThanDailyCacheNeedsRefresh() {
        val now = 2 * 24 * 60 * 60 * 1000L
        assertTrue(ArabicDialectWordSource.needsRefresh(hasAllFiles = false, lastSuccessMillis = now, nowMillis = now))
        assertTrue(ArabicDialectWordSource.needsRefresh(hasAllFiles = true, lastSuccessMillis = now - 24 * 60 * 60 * 1000L, nowMillis = now))
        assertFalse(ArabicDialectWordSource.needsRefresh(hasAllFiles = true, lastSuccessMillis = now - 60_000L, nowMillis = now))
    }
}
