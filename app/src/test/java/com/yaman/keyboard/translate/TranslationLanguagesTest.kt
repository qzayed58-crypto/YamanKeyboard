package com.yaman.keyboard.translate

import org.junit.Assert.*
import org.junit.Test

class TranslationLanguagesTest {
    @Test fun codesAreUnique() = assertEquals(TranslationLanguages.all.size, TranslationLanguages.all.map { it.code }.toSet().size)
    @Test fun hasTheUsersLanguagesFirst() = assertEquals(listOf("ar", "en", "id"), TranslationLanguages.all.take(3).map { it.code })
    @Test fun hasManyLanguages() = assertTrue(TranslationLanguages.all.size > 200)
    @Test fun autoIsNotATarget() = assertNull(TranslationLanguages.byCode(TranslationLanguages.AUTO))
    @Test fun lookupIsCaseInsensitive() = assertEquals("Chinese (Simplified)", TranslationLanguages.byCode("zh-cn")?.name)
}
