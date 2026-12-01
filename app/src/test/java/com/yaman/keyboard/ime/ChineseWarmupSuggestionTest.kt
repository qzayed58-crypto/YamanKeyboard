package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChineseWarmupSuggestionTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun enabledInstalledPackIsLoadedIntoWarmupAndToneFilteringIsPreserved() {
        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        val records = listOf(
            ChinesePinyinRecord("你", "ni3"),
            ChinesePinyinRecord("泥", "ni2"),
            ChinesePinyinRecord("拟", "ni3"),
            ChinesePinyinRecord("尼", "ni2"),
            ChinesePinyinRecord("妮", "ni1"),
            ChinesePinyinRecord("逆", "ni4"),
            ChinesePinyinRecord("倪", "ni2"),
        )
        installChinesePackFixture(context, records)

        val inactiveWarmup = SuggestionEngine.loadInitialWarmup(context, setOf(Lang.EN.id, Lang.AR.id))
        assertFalse(inactiveWarmup.hasOptionalLanguageSuggestions(Lang.ZH))

        val warmup = SuggestionEngine.loadInitialWarmup(context, setOf(Lang.EN.id, Lang.AR.id, Lang.ZH.id))
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.ZH))
        assertEquals(4, warmup.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 4).size)
        assertEquals(7, warmup.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).size)
        assertEquals("你", warmup.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).first())
        assertTrue(warmup.suggest("nǐ", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).containsAll(listOf("你", "拟")))
        assertFalse(warmup.suggest("nǐ", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).contains("泥"))
    }

    private fun installChinesePackFixture(context: Context, records: List<ChinesePinyinRecord>) {
        val directory = ChineseLanguagePackManager.installDirectory(context)
        assertTrue("Could not create Chinese fixture directory", directory.mkdirs())
        val wordsBytes = records.map { it.word }.distinct().joinToString("\n", postfix = "\n").toByteArray(Charsets.UTF_8)
        val pinyinBytes = records.joinToString("\n", postfix = "\n") { "${it.word}\t${it.pinyin}" }
            .toByteArray(Charsets.UTF_8)
        File(directory, ChineseLanguagePackPolicy.WORDS_FILE).writeBytes(wordsBytes)
        File(directory, ChineseLanguagePackPolicy.PINYIN_FILE).writeBytes(pinyinBytes)
        File(directory, ChineseLanguagePackPolicy.NOTICE_FILE).writeText("test notice\n", Charsets.UTF_8)
        File(directory, ChineseLanguagePackPolicy.LICENSE_FILE).writeText("test license\n", Charsets.UTF_8)
        val files = JSONObject()
            .put(ChineseLanguagePackPolicy.WORDS_FILE, fileSpec(records.map { it.word }.distinct().size, wordsBytes))
            .put(ChineseLanguagePackPolicy.PINYIN_FILE, fileSpec(records.size, pinyinBytes))
        File(directory, ChineseLanguagePackPolicy.MANIFEST_FILE).writeText(
            JSONObject().put("language", ChineseLanguagePackPolicy.LANGUAGE_NAME).put("files", files).toString(),
            Charsets.UTF_8,
        )
        assertTrue(ChineseLanguagePackManager.isInstalled(context))
    }

    private fun fileSpec(entries: Int, bytes: ByteArray): JSONObject = JSONObject()
        .put("entries", entries)
        .put("bytes", bytes.size)
        .put("sha256", LanguagePackManifestPolicy.sha256(bytes))

    private class FileBackedMockContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }
}
