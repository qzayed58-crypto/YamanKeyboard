package com.yaman.keyboard.ime

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledSpanishLanguagePackTest {
    @Test
    fun bundledSpanishPackIsVerifiedAndFeedsImmediateSuggestions() {
        val repositoryRoot = findRepositoryRoot()
        val directory = File(repositoryRoot, "app/src/main/assets/${RomanceLanguagePackPolicy.SPANISH_ASSET_DIRECTORY}")
        val manifestBytes = File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE).readBytes()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            RomanceLanguagePackPolicy.manifestLanguage(Lang.ES),
            listOf(RomanceLanguagePackPolicy.manifestDataNames(Lang.ES)),
        )
        assertEquals(RomanceLanguagePackPolicy.entryNames(Lang.ES), directory.listFiles()?.map { it.name }?.toSet())

        val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONArray("licenses")
        val licenseNames = (0 until licenses.length()).map { licenses.getString(it) }.toSet()
        assertEquals(
            setOf(
                RomanceLanguagePackPolicy.MPL_20_FILE,
                RomanceLanguagePackPolicy.MPL_11_FILE,
                RomanceLanguagePackPolicy.WORDFREQ_NOTICE_FILE,
                RomanceLanguagePackPolicy.CC_LICENSE_FILE,
            ),
            licenseNames,
        )
        manifest.files.forEach { (name, spec) ->
            val bytes = File(directory, name).readBytes()
            assertEquals(name, spec.bytes, bytes.size.toLong())
            assertEquals(name, spec.sha256, LanguagePackManifestPolicy.sha256(bytes))
        }

        val expectedWordCount = manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries
        assertEquals(100_000, expectedWordCount)
        RomanceSuggestionDictionary.validateFiles(directory, Lang.ES, expectedWordCount)
        val dictionary = RomanceSuggestionDictionary.open(directory, Lang.ES, expectedWordCount)
        val engine = SuggestionEngine.defaultForTests(spanishDictionary = dictionary)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ES))

        val beforeTyping = engine.suggest("", "", enabled = false, language = Lang.ES, maxSuggestions = 4)
        assertEquals(4, beforeTyping.size)
        assertTrue(beforeTyping.all { isSuggestionLanguageText(it, Lang.ES) })
        listOf(4, 7).forEach { limit ->
            val candidates = engine.suggest("a", "", enabled = false, language = Lang.ES, maxSuggestions = limit)
            assertEquals("Spanish must return $limit bundled candidates", limit, candidates.size)
            assertTrue(candidates.all { normalizeSuggestionText(it, Lang.ES).startsWith("a") })
            assertTrue(candidates.all { isSuggestionLanguageText(it, Lang.ES) })
            assertFalse(candidates.any(SharedSuggestionPolicy::containsBlockedWord))
        }
    }

    private fun findRepositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets/${RomanceLanguagePackPolicy.SPANISH_ASSET_DIRECTORY}/manifest.json").isFile }
        ?: error("Could not locate repository root from ${File(".").canonicalPath}")
}
