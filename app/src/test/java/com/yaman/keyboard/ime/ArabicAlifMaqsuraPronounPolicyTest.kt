package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicAlifMaqsuraPronounPolicyTest {
    @Test fun firstPersonReplacesWithoutAppending() {
        val forms = ArabicAlifMaqsuraPronounPolicy.forms("على")
        assertEquals("علي", forms.first())
        assertTrue(forms.containsAll(listOf("عليه", "عليها", "عليهم", "عليهما", "عليهن", "عليك", "عليكم", "عليكما", "عليكن", "علينا")))
        assertFalse(forms.contains("عليي"))
        assertEquals(11, forms.size)
    }

    @Test fun otherBasesFollowTheSamePattern() {
        assertTrue(ArabicAlifMaqsuraPronounPolicy.forms("إلى").containsAll(listOf("إلي", "إليه", "إليكما", "إليهن")))
        assertTrue(ArabicAlifMaqsuraPronounPolicy.forms("لدى").containsAll(listOf("لدي", "لديكن", "لديهن")))
    }

    @Test fun engineSuggestsGeneratedFormsFromThePrefix() {
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("على", "علم"))
        val result = engine.suggest(prefix = "عليك", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("عليكم") || result.contains("عليكما") || result.contains("عليكن"))
    }
}
