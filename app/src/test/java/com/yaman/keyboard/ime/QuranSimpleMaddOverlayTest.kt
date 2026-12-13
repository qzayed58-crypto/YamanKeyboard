package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class QuranSimpleMaddOverlayTest {
    @Test fun parsesOverlayRowsAndAppliesInsertionsFromRightToLeft() {
        val entries = QuranSimpleMaddOverlay.parseLines(
            listOf(
                "# source and format note",
                "2:278\t3=0653;12=0653",
            ),
        )

        assertEquals("يَآ الرِّبَآ", QuranSimpleMaddOverlay.apply("يَا الرِّبَا", entries["2:278"]))
    }

    @Test fun addsMaddaAfterAnExistingDaggerAlefWithoutChangingIt() {
        val base = "رَأَىٰ"

        assertEquals("رَأَىٰٓ", QuranSimpleMaddOverlay.apply(base, "${base.length}=0653"))
    }

    @Test fun insertsAnOmittedLongVowelLetterTogetherWithItsMadda() {
        assertEquals("بَوٓتَ", QuranSimpleMaddOverlay.apply("بَتَ", "2=0648+0653"))
    }
}
