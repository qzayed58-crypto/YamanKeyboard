package com.yaman.keyboard.ime

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinesePinyinIndexPerformanceTest {
    @Test fun repeatedFirstPageLookupsStayResponsiveForALargePinyinBucket() {
        val records = (0 until 20_000).map { index ->
            ChinesePinyinRecord(String(Character.toChars(0x4E00 + index)), "ni3")
        }
        val index = ChinesePinyinIndex(records)

        val started = System.nanoTime()
        repeat(50) {
            val firstLetterPage = index.suggestPage("n", pageSize = 7, firstPageSize = 7)
            assertEquals(7, firstLetterPage.candidates.size)
            assertTrue(firstLetterPage.hasMore)
            assertEquals("一", firstLetterPage.candidates.first())

            val page = index.suggestPage("ni", pageSize = 7, firstPageSize = 7)
            assertEquals(7, page.candidates.size)
            assertTrue(page.hasMore)
            assertEquals("你", page.candidates.first())
        }
        val elapsed = System.nanoTime() - started

        assertTrue(
            "100 first-page lookups through a 20k-entry Pinyin bucket took ${TimeUnit.NANOSECONDS.toMillis(elapsed)}ms",
            elapsed < TimeUnit.SECONDS.toNanos(5),
        )
    }
}
