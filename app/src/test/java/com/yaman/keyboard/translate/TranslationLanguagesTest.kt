package com.yaman.keyboard.translate

import org.junit.Assert.*
import org.junit.Test

class TranslationLanguagesTest {
    @Test fun codesAreUnique() = assertEquals(TranslationLanguages.all.size, TranslationLanguages.all.map { it.code }.toSet().size)
    @Test fun hasTheUsersLanguagesFirst() = assertEquals(listOf("ar", "en", "id"), TranslationLanguages.all.take(3).map { it.code })
    @Test fun hasManyLanguages() = assertTrue(TranslationLanguages.all.size > 200)
    @Test fun autoIsNotATarget() = assertNull(TranslationLanguages.byCode(TranslationLanguages.AUTO))
    @Test fun lookupIsCaseInsensitive() = assertEquals("Chinese (Simplified)", TranslationLanguages.byCode("zh-cn")?.name)
    @Test fun targetPickerKeepsSimplifiedAndTraditionalChineseSeparateWhenLocalEngineAliasesThem() {
        val languages = TranslationLanguages.targetPickerLanguages(
            localLanguageSupported = { it in setOf("zh-CN", "zh-TW", "he", "iw") },
            canonicalLanguageCode = { code -> when (code) {
                "zh-CN", "zh-TW" -> "zh"
                "he", "iw" -> "he"
                else -> code
            } },
        )
        assertEquals(listOf("zh-CN", "zh-TW", "he"), languages.map { it.code })
    }
    @Test fun chineseApiTargetsRemainSupportedWithoutLocalEngineSupport() {
        assertTrue(TranslationLanguages.isSupportedTarget("zh-CN") { false })
        assertTrue(TranslationLanguages.isSupportedTarget("zh-TW") { false })
    }
    @Test fun recentLanguageMovesToFrontWithoutDuplicates() {
        val result = TranslationLanguages.recordRecent(listOf("fr", "de", "ar", "it", "en"), "DE")
        assertEquals(listOf("DE", "fr", "ar", "it", "en"), result)
    }
    @Test fun recentLanguagesKeepUpToTen() {
        val codes = listOf("fr", "de", "ar", "it", "en", "es", "tr", "ru", "ja", "ko", "hi")
        val result = TranslationLanguages.recordRecent(codes, "fa")
        assertEquals(listOf("fa") + codes.take(9), result)
    }
    @Test fun recentLanguagesComeFirstAndRemainingLanguagesKeepTheirOrder() {
        val available = listOf(
            TranslationLanguage("ar", "Arabic"),
            TranslationLanguage("de", "German"),
            TranslationLanguage("en", "English"),
            TranslationLanguage("fr", "French"),
        )
        val (recent, remaining) = TranslationLanguages.prioritize(available, listOf("fr", "AR", "missing", "fr"))
        assertEquals(listOf("fr", "ar"), recent.map { it.code })
        assertEquals(listOf("de", "en"), remaining.map { it.code })
    }
}
