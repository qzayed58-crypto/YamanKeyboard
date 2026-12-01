package com.yaman.keyboard.ime

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledJapaneseLanguagePackTest {
    @Test
    fun bundledJapanesePackIsVerifiedAndFeedsImmediateReadingSuggestions() {
        val repositoryRoot = findRepositoryRoot()
        val root = File(repositoryRoot, "app/src/main/assets/${JapaneseLanguagePackPolicy.ASSET_DIRECTORY}")
        val manifestBytes = File(root, JapaneseLanguagePackPolicy.MANIFEST_FILE).readBytes()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            JapaneseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(JapaneseLanguagePackPolicy.WORD_FILE, JapaneseLanguagePackPolicy.READINGS_FILE)),
        )
        val words = LanguagePackManifestPolicy.verifyWordFile(
            File(root, JapaneseLanguagePackPolicy.WORD_FILE).readBytes(),
            manifest.files.getValue(JapaneseLanguagePackPolicy.WORD_FILE),
            Lang.JA,
        )
        val readings = JapaneseLanguagePackManager.verifyReadingFile(
            File(root, JapaneseLanguagePackPolicy.READINGS_FILE).readBytes(),
            manifest.files.getValue(JapaneseLanguagePackPolicy.READINGS_FILE),
        )
        val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
        JapaneseLanguagePackPolicy.supportFiles.forEach { name ->
            val bytes = File(root, name).readBytes()
            val spec = licenses.getJSONObject(name)
            assertEquals(spec.getLong("bytes"), bytes.size.toLong())
            assertEquals(spec.getString("sha256"), LanguagePackManifestPolicy.sha256(bytes))
        }

        assertEquals(JapaneseLanguagePackPolicy.WORD_COUNT, words.size)
        assertEquals(JapaneseLanguagePackPolicy.READING_COUNT, readings.size)
        assertTrue(readings.any { it.reading == "にほん" && it.word == "日本" })
        assertTrue(readings.any { it.reading == "にっぽん" && it.word == "日本" })
        assertFalse(readings.any { SharedSuggestionPolicy.containsBlockedWord(it.word) })

        val engine = SuggestionEngine.defaultForTests(japaneseReadingRecords = readings)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.JA))
        assertTrue(engine.suggest("にほ", "", enabled = false, language = Lang.JA, maxSuggestions = 7).contains("日本"))
        val beforeTyping = engine.suggest("", "", enabled = false, language = Lang.JA, maxSuggestions = 4)
        assertEquals(4, beforeTyping.size)
        assertTrue(beforeTyping.all { isSuggestionLanguageText(it, Lang.JA) })
    }

    private fun findRepositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets/${JapaneseLanguagePackPolicy.ASSET_DIRECTORY}/manifest.json").isFile }
        ?: error("Could not locate repository root from ${File(".").canonicalPath}")
}
