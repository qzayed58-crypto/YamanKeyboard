package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseSuggestionEngineIntegrationTest {
    private val records = listOf(
        ChinesePinyinRecord("你好", "ni3 hao3"),
        ChinesePinyinRecord("尼好", "ni2 hao3"),
        ChinesePinyinRecord("你号", "ni3 hao4"),
        ChinesePinyinRecord("你", "ni3"),
        ChinesePinyinRecord("泥", "ni2"),
    )

    @Test fun chineseWritingSuggestionsRequireAnInstalledPinyinIndexAndUseThePublicEngineRoute() {
        val withoutPack = SuggestionEngine.defaultForTests()
        assertFalse(withoutPack.hasOptionalLanguageSuggestions(Lang.ZH))
        assertTrue(withoutPack.suggest("ni3", "", language = Lang.ZH).isEmpty())

        val withPack = SuggestionEngine.defaultForTests(chinesePinyinRecords = records)
        assertTrue(withPack.hasOptionalLanguageSuggestions(Lang.ZH))

        val candidates = withPack.suggest(
            prefix = "ni3",
            beforeWord = "",
            language = Lang.ZH,
            maxSuggestions = 7,
        )
        assertEquals(listOf("你", "你好", "你号"), candidates)
        assertTrue(candidates.all { isLearnableSuggestionWord(it, Lang.ZH) })
    }

    @Test fun pinyinToneInputSelectsChineseCharactersRatherThanOtherLanguageVocabulary() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("nihao", "nice"),
            chinesePinyinRecords = records,
        )

        assertEquals(listOf("你好"), engine.suggest("ni3hao3", "", language = Lang.ZH))
        assertEquals(listOf("泥", "尼好"), engine.suggest("ni2", "", language = Lang.ZH))
        assertTrue(engine.suggest("ni3hao3", "", language = Lang.EN).none { it in setOf("你好", "尼好", "你号") })
    }
}
