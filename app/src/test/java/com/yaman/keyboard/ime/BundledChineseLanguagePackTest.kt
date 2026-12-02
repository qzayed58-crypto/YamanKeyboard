package com.yaman.keyboard.ime

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledChineseLanguagePackTest {
    @Test
    fun bundledSingleHanziPackIsVerifiedAndFeedsExactPinyinSuggestions() {
        val repositoryRoot = listOf(File("."), File(".."), File("../.."))
            .map { it.canonicalFile }
            .firstOrNull { File(it, "app/src/main/assets/${ChineseLanguagePackPolicy.ASSET_DIRECTORY}/manifest.json").isFile }
            ?: error("Could not locate the repository root from ${File(".").canonicalPath}")
        val root = File(repositoryRoot, "app/src/main/assets/${ChineseLanguagePackPolicy.ASSET_DIRECTORY}")
        val manifestBytes = File(root, ChineseLanguagePackPolicy.MANIFEST_FILE).readBytes()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            ChineseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(ChineseLanguagePackPolicy.WORDS_FILE, ChineseLanguagePackPolicy.PINYIN_FILE, "chinese_pinyin.bin")),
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
        val binaryIndex = File(root, "chinese_pinyin.bin").readBytes()
        val binarySpec = manifest.files.getValue("chinese_pinyin.bin")

        assertEquals(11_267, words.size)
        assertEquals(words.size, words.toSet().size)
        assertTrue(words.all(::isSingleHanCharacter))
        assertEquals(17_327, records.size)
        assertEquals(records.size, records.map { it.word to it.pinyin }.toSet().size)
        assertTrue(records.all { isSingleHanCharacter(it.word) })
        assertEquals(records.size, binarySpec.entries)
        assertEquals(binarySpec.bytes, binaryIndex.size.toLong())
        assertEquals(binarySpec.sha256, LanguagePackManifestPolicy.sha256(binaryIndex))
        assertTrue(records.any { it.word == "你" && it.pinyin == "ni3" })
        assertFalse(records.any { SharedSuggestionPolicy.containsBlockedWord(it.word) })

        val binaryReader = ChinesePinyinBinaryReader.fromBuffer(ByteBuffer.wrap(binaryIndex))
        assertEquals(records.size, binaryReader.size)
        records.forEachIndexed { recordId, record ->
            val binaryRecord = binaryReader.recordAt(recordId)
            assertEquals(record.word, binaryRecord.word)
            assertEquals(record.pinyin, binaryRecord.pinyin)
        }
        val mappedIndex = ChinesePinyinIndex(binaryReader)
        val firstLetterPage = mappedIndex.suggestPage("n", pageSize = 7)
        assertEquals(7, firstLetterPage.candidates.size)
        assertTrue(firstLetterPage.hasMore)
        assertTrue(firstLetterPage.candidates.all(::isSingleHanCharacter))
        assertTrue(mappedIndex.suggest("ni").contains("你"))
        assertTrue(mappedIndex.matchesInput("你", "nǐ"))
        assertTrue(mappedIndex.suggest("ni3 hao3").isEmpty())
        assertFalse(mappedIndex.matchesInput("你", "ni3 hao3"))
        assertTrue(mappedIndex.topCandidates(7).isEmpty())

        val engine = SuggestionEngine.defaultForTests(chinesePinyinRecords = records)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ZH))
        val untoned = engine.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7)
        assertTrue(untoned.contains("你"))
        assertTrue(untoned.all(::isSingleHanCharacter))
        assertTrue(engine.suggest("ni3", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("你"))
        assertFalse(engine.suggest("ni2", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("你"))
        assertTrue(engine.suggest("ni3 hao3", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).isEmpty())
        assertTrue(engine.suggest("", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).isEmpty())

        val mappedEngine = SuggestionEngine.defaultForTests(
            mappedChinesePinyinReader = ChinesePinyinBinaryReader.fromBuffer(ByteBuffer.wrap(binaryIndex)),
        )
        assertTrue(mappedEngine.hasOptionalLanguageSuggestions(Lang.ZH))
        assertTrue(mappedEngine.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("你"))
        assertTrue(mappedEngine.suggest("ni3", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("你"))
        assertTrue(mappedEngine.suggest("", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).isEmpty())
    }
}
