package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YemeniShinPronounTest {
    @Test fun shinIsFeminineAddresseeObjectPronounInYemeniOnly() {
        val yemeni = VerbSuggestions.suggestObjectForms("عرف", setOf("yemen"))
        assertTrue("عرفش" in yemeni)
        assertTrue("عرفوش" in yemeni)
        val general = VerbSuggestions.suggestObjectForms("عرف", emptySet())
        assertTrue("عرفك" in general)
        assertFalse("عرفش" in general)
    }

    @Test fun shinAttachesInPresentAndImperativeLikeKaf() {
        assertTrue("يعرفش" in VerbSuggestions.suggestPresentObjectForms("عرف", setOf("yemen")))
        assertTrue("اعرفش" in VerbSuggestions.suggestImperativeObjectForms("عرف", setOf("yemen")))
    }
}
