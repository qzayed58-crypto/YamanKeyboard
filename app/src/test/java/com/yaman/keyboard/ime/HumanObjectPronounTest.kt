package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanObjectPronounTest {
    @Test fun thingObjectVerbsTakeNoHumanPronouns() {
        val past = VerbSuggestions.suggestObjectForms("كتب", setOf("yemen"))
        assertFalse("كتبك" in past)
        assertFalse("كتبني" in past)
        assertFalse("كتبش" in past)
        assertFalse("كتبهم" in past)
        assertTrue("كتبها" in past)
        val present = VerbSuggestions.suggestPresentObjectForms("كتب", setOf("yemen"))
        assertFalse("يكتبك" in present)
        assertFalse("يكتبش" in present)
        assertTrue("يكتبها" in present)
        assertFalse("اكتبني" in VerbSuggestions.suggestImperativeObjectForms("كتب", setOf("yemen")))
    }

    @Test fun humanObjectVerbsKeepAllPronouns() {
        val past = VerbSuggestions.suggestObjectForms("عرف", setOf("yemen"))
        assertTrue("عرفني" in past)
        assertTrue("عرفك" in past)
        assertTrue("عرفش" in past)
        assertTrue("عرفهم" in past)
        assertTrue("ضربني" in VerbSuggestions.suggestObjectForms("ضرب", setOf("yemen")))
        assertTrue("شافش" in VerbSuggestions.suggestObjectForms("شاف", setOf("yemen")))
        assertTrue("خلّاش" in VerbSuggestions.suggestObjectForms("خلّى", setOf("yemen")))
        assertTrue("حبّش" in VerbSuggestions.suggestObjectForms("حب", setOf("yemen")))
    }
}
