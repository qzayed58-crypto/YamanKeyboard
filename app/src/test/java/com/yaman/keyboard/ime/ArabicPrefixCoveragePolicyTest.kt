package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicPrefixCoveragePolicyTest {
    @Test
    fun thirtyPercentOfLetters() {
        // ك is one of three letters of كيف (33%), but one of four of كتاب (25%).
        assertTrue(ArabicPrefixCoveragePolicy.covers("ك", "كيف"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ك", "كتاب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("م", "منذ"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ي", "يكتب"))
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
        // ال is 2 of 6 letters of الكتاب (33%); المدرسة needs one more letter.
        assertTrue(ArabicPrefixCoveragePolicy.covers("ال", "الكتاب"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ال", "المدرسة"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("الم", "المدرسة"))
    }

    @Test
    fun tashkeelIsIgnored() {
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("كَتَبَ"))
    }
}
