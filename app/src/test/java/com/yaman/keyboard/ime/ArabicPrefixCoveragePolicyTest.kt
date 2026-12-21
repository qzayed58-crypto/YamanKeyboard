package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicPrefixCoveragePolicyTest {
    @Test
    fun twentyFivePercentOfLetters() {
        // ك is one of three letters of كيف, and one of four of كتاب (exactly 25%).
        assertTrue(ArabicPrefixCoveragePolicy.covers("ك", "كيف"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("ك", "كتاب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("م", "منذ"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("ي", "يكتب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("كت", "كتابة"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("كتا", "كتابي"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ك", "كتابي"))
    }

    @Test
    fun everyTypedLetterCountsIncludingAl() {
        assertEquals(2, ArabicPrefixCoveragePolicy.countedLength("ال"))
        assertEquals(5, ArabicPrefixCoveragePolicy.countedLength("الكتب"))
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("إلى"))
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("إلا"))
        // ال is 2 of 6 letters of الكتاب and 2 of 7 of المدرسة; both pass a quarter.
        assertTrue(ArabicPrefixCoveragePolicy.covers("ال", "الكتاب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("ال", "المدرسة"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("الم", "المدرسة"))
    }

    @Test
    fun tashkeelIsIgnored() {
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("كَتَبَ"))
    }
}
