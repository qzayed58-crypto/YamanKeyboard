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
        // الواو التي عليها همزة بثلاث واوات: ووو -> ؤ، وتبقى وو كما هي.
        assertEquals("ؤ", ArabicAlefSwapPolicy.replacement("و", "وو"))
        assertNull(ArabicAlefSwapPolicy.replacement("و", "و"))
        assertEquals(2, ArabicAlefSwapPolicy.deleteCount("ؤ"))
        assertEquals(1, ArabicAlefSwapPolicy.deleteCount("إ"))
        // الألف المقصورة مرتين تساوي ألفاً مقصورة عليها همزة: ىى -> ئ.
        assertEquals("ئ", ArabicAlefSwapPolicy.replacement("ى", "ى"))
        assertEquals("ئ", ArabicAlefSwapPolicy.replacement("ى", "يى"))
        assertEquals(1, ArabicAlefSwapPolicy.deleteCount("ئ"))
        assertNull(ArabicAlefSwapPolicy.replacement("ى", "ب"))
        assertNull(ArabicAlefSwapPolicy.replacement("ى", "ي"))
        assertNull(ArabicAlefSwapPolicy.replacement("ا", "ب"))
        assertNull(ArabicAlefSwapPolicy.replacement("ء", "ا"))
        assertNull(ArabicAlefSwapPolicy.replacement("ا", null))
    }
}
