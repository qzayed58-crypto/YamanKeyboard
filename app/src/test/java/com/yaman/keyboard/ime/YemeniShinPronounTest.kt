package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YemeniShinPronounTest {
    @Test fun shinIsFeminineAddresseeObjectPronounInYemeniOnly() {
        val yemeni = VerbSuggestions.suggestObjectForms("عرف", setOf("yemen"))
        assertTrue("عرفش" in yemeni)
        assertTrue("عرفوش" in yemeni)
        assertTrue("عرفنش" in yemeni)
        assertFalse("عرفناش" in yemeni)
        assertFalse("عرفتموش" in yemeni)
        assertFalse("عرفتوش" in yemeni)
        val general = VerbSuggestions.suggestObjectForms("عرف", emptySet())
        assertTrue("عرفك" in general)
        assertFalse("عرفش" in general)
    }

    @Test fun shinNeverWithPresentOrImperative() {
        assertFalse("يعرفش" in VerbSuggestions.suggestPresentObjectForms("عرف", setOf("yemen")))
        assertFalse("اعرفش" in VerbSuggestions.suggestImperativeObjectForms("عرف", setOf("yemen")))
        assertFalse("بيعرفش" in VerbSuggestions.suggestGeneralBaPresentObjectForms("عرف", setOf("yemen")))
    }
}
