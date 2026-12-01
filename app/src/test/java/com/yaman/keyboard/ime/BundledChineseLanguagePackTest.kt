package com.yaman.keyboard.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledChineseLanguagePackTest {
    @Test
    fun bundledChinesePackIsVerifiedAndFeedsImmediatePinyinSuggestions() {
        val repositoryRoot = listOf(File("."), File(".."), File("../.."))
            .map { it.canonicalFile }
            .firstOrNull { File(it, "app/src/main/assets/${ChineseLanguagePackPolicy.ASSET_DIRECTORY}/manifest.json").isFile }
            ?: error("Could not locate the repository root from ${File(".").canonicalPath}")
        val root = File(repositoryRoot, "app/src/main/assets/${ChineseLanguagePackPolicy.ASSET_DIRECTORY}")
        val manifestBytes = File(root, ChineseLanguagePackPolicy.MANIFEST_FILE).readBytes()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            ChineseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(ChineseLanguagePackPolicy.WORDS_FILE, ChineseLanguagePackPolicy.PINYIN_FILE)),
        )
        val words = LanguagePackManifestPolicy.verifyWordFile(
            File(root, ChineseLanguagePackPolicy.WORDS_FILE).readBytes(),
            manifest.files.getValue(ChineseLanguagePackPolicy.WORDS_FILE),
            Lang.ZH,
        )
        val records = ChineseLanguagePackManager.verifyPinyinFile(
            File(root, ChineseLanguagePackPolicy.PINYIN_FILE).readBytes(),
            manifest.files.getValue(ChineseLanguagePackPolicy.PINYIN_FILE),
        )

        assertEquals(152_237, words.size)
        assertEquals(154_091, records.size)
        assertTrue(records.any { it.word == "你" && it.pinyin == "ni3" })
        assertTrue(records.any { it.word == "你们" && it.pinyin == "ni3 men5" })
        assertFalse(records.any { SharedSuggestionPolicy.containsBlockedWord(it.word) })

        val engine = SuggestionEngine.defaultForTests(chinesePinyinRecords = records)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ZH))
        assertEquals("你", engine.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).first())
        assertTrue(engine.suggest("ni3", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("你"))
        val beforeTyping = engine.suggest("", "", enabled = false, language = Lang.ZH, maxSuggestions = 4)
        assertEquals(4, beforeTyping.size)
        assertTrue(beforeTyping.all { isSuggestionLanguageText(it, Lang.ZH) })
    }
}
