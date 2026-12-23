package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftPolicyTest {
    @Test fun shortTapIsOneCapitalThenOff() {
        // نقرة قصيرة: كبير لحرف واحد، والنقرة التالية تصغّر.
        assertEquals(ShiftState.ON, ShiftPolicy.onShortTap(ShiftState.OFF, now = 1_000, lastTap = 0))
        assertEquals(ShiftState.OFF, ShiftPolicy.onShortTap(ShiftState.ON, now = 2_000, lastTap = 1_000))
    }

    @Test fun longPressIsCapsLockUntilTappedAgain() {
        // مطوّلة: كابيتال ثابت، ومطوّلة أخرى أو نقرة قصيرة تلغيه.
        assertEquals(ShiftState.CAPS, ShiftPolicy.onLongPress(ShiftState.OFF))
        assertEquals(ShiftState.CAPS, ShiftPolicy.onLongPress(ShiftState.ON))
        assertEquals(ShiftState.OFF, ShiftPolicy.onLongPress(ShiftState.CAPS))
        assertEquals(ShiftState.OFF, ShiftPolicy.onShortTap(ShiftState.CAPS, now = 5_000, lastTap = 0))
    }

    @Test fun emptyFieldAndLineStartCapitalize() {
        // حذف حتى الخلو أو إرسال ثم خلو: المكان خالٍ تماماً فيعود كبيراً.
        assertTrue(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "", false, manualLowercaseAtLineStart = false))
        assertTrue(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "first line\n", false, manualLowercaseAtLineStart = false))
        assertTrue(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "first line\n  ", false, manualLowercaseAtLineStart = false))
        // منتصف نص لا يتغير.
        assertFalse(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "ordinary words", false, manualLowercaseAtLineStart = false))
    }

    @Test fun manualLowercaseAtLineStartIsNotRaisedAgain() {
        // صغّرها بنفسه في بداية السطر: لا تعود كبيرة في وجهه.
        assertFalse(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "", false, manualLowercaseAtLineStart = true))
        assertFalse(ShiftPolicy.shouldAutoCapitalize(Lang.EN, "first line\n", false, manualLowercaseAtLineStart = true))
        assertTrue(ShiftPolicy.isLineStart(""))
        assertTrue(ShiftPolicy.isLineStart("first line\n  "))
        assertFalse(ShiftPolicy.isLineStart("ordinary words"))
        assertFalse(ShiftPolicy.isLineStart(null))
    }
}
