package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryLanguagePolicyTest {
    private val available = Lang.builtInLanguageIds

    @Test fun twoEnabledLanguagesLeaveSevenTemporaryOptions() {
        val options = TemporaryLanguagePolicy.options(available, listOf("ar", "en"), "ar-SA")
        assertEquals(7, options.size)
        assertEquals(listOf("tr", "id", "zh", "ko", "ja", "fr", "es"), options.map { it.id })
        // أسماؤها بلغة نظام الهاتف فقط: عربية هنا، لا بلغاتها الأصلية.
        assertTrue(options.all { it.label.any { ch -> ch in '؀'..'ۿ' } })
        assertEquals(4, TemporaryLanguagePolicy.COLUMNS)
        assertEquals(2, TemporaryLanguagePolicy.rows(options.size))
    }

    @Test fun englishSystemLanguageShowsEnglishNamesOnly() {
        val options = TemporaryLanguagePolicy.options(available, listOf("ar", "en"), "en-US")
        assertEquals(7, options.size)
        assertTrue(options.all { it.label.all { ch -> ch.code < 128 } })
    }

    @Test fun temporaryLanguageIsFullyActiveLikeEnabled() {
        // مؤقتة تعمل: بكامل صلاحيات المفعّلة اقتراحات وتعلماً وكل شيء.
        assertTrue(TemporaryLanguagePolicy.isFullyActive("tr", listOf("ar", "en"), "ar"))
        assertTrue(TemporaryLanguagePolicy.isFullyActive("ar", listOf("ar", "en"), null))
        // غير مفعّلة ولا مؤقتة تعمل: لا صلاحيات.
        assertTrue(!TemporaryLanguagePolicy.isFullyActive("tr", listOf("ar", "en"), null))
    }

    @Test fun allEnabledLeavesNoTemporaryOptions() {
        assertTrue(TemporaryLanguagePolicy.options(available, available, "ar").isEmpty())
        assertEquals(0, TemporaryLanguagePolicy.rows(0))
        assertEquals(1, TemporaryLanguagePolicy.rows(4))
        assertEquals(2, TemporaryLanguagePolicy.rows(5))
    }
}
