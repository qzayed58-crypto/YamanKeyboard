package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PunctuationKeyPolicyTest {
    private val base = Lang.AR.layout

    @Test fun lastUsedMarkBecomesTheKeyAndTheOthersMoveToPopup() {
        val key = PunctuationKeyPolicy.apply(base, "؟").rows.last()[2]
        assertEquals("؟", key.label)
        assertEquals(KeyAction.Text("؟"), key.action)
        assertEquals(true, "،" in key.popup)
        assertEquals(false, "؟" in key.popup)
        assertEquals(PunctuationKeyPolicy.marks(base).size, key.popup.size + 1)
    }

    @Test fun defaultOrUnknownMarkKeepsTheLayout() {
        assertSame(base, PunctuationKeyPolicy.apply(base, null))
        assertSame(base, PunctuationKeyPolicy.apply(base, "،"))
        assertSame(base, PunctuationKeyPolicy.apply(base, "x"))
    }

    @Test fun alefSwap() {
        assertEquals("إ", ArabicAlefSwapPolicy.replacement("ء", "ء"))
        // الألف الممدودة تساوي ثلاثة ألف لا اثنين: ااا -> آ، وتبقى اا كما هي.
        assertEquals("آ", ArabicAlefSwapPolicy.replacement("ا", "اا"))
        assertNull(ArabicAlefSwapPolicy.replacement("ا", "ا"))
        assertEquals(2, ArabicAlefSwapPolicy.deleteCount("آ"))
        assertEquals(1, ArabicAlefSwapPolicy.deleteCount("إ"))
        assertNull(ArabicAlefSwapPolicy.replacement("ا", "ب"))
        assertNull(ArabicAlefSwapPolicy.replacement("ء", "ا"))
        assertNull(ArabicAlefSwapPolicy.replacement("ا", null))
    }
}
