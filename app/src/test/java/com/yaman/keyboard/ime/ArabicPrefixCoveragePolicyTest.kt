package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicPrefixCoveragePolicyTest {
    @Test
    fun thirtyPercentOfLettersIsEnough() {
        assertTrue(ArabicPrefixCoveragePolicy.covers("م", "من"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("م", "منذ"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("م", "منزل"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("كي", "كيفا"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ي", "يكتب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("كت", "كتابي"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ك", "كتابي"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("مدر", "مدرسه"))
    }

    @Test
    fun definiteArticleIsNotCountedButIlaIs() {
        assertEquals(0, ArabicPrefixCoveragePolicy.countedLength("ال"))
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("الكتب"))
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("إلى"))
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("إلا"))
        assertFalse(ArabicPrefixCoveragePolicy.covers("ال", "الكتاب"))
        assertTrue(ArabicPrefixCoveragePolicy.covers("الك", "الكتاب".substring(0, 4)))
        assertTrue(ArabicPrefixCoveragePolicy.covers("الكت", "الكتاب"))
    }

    @Test
    fun tashkeelIsIgnored() {
        assertEquals(3, ArabicPrefixCoveragePolicy.countedLength("كَتَبَ"))
    }
}
