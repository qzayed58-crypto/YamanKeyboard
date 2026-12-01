package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RomanceLanguagePackArtifactTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun backgroundUpdateCheckLeavesUndownloadedRomancePacksUnavailable() {
        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        listOf(Lang.FR, Lang.ES).forEach { language ->
            val manager = RomanceLanguagePackManager(context, language) {}
            try {
                assertFalse(manager.updateInstalledPackIfNeeded())
                assertFalse(RomanceLanguagePackManager.isInstalled(context, language))
            } finally {
                manager.close()
            }
        }
    }

    @Test
    fun frenchThenSpanishArchivesInstallSeparatelyAndRemainInactiveUntilAdded() {
        val frenchArchive = repositoryArchive("french-language-pack.zip")
        val spanishArchive = repositoryArchive("spanish-language-pack.zip")
        assertArtifact(frenchArchive, RomanceLanguagePackPolicy.FRENCH_ARCHIVE_BYTES, RomanceLanguagePackPolicy.FRENCH_ARCHIVE_SHA256)
        assertArtifact(spanishArchive, RomanceLanguagePackPolicy.SPANISH_ARCHIVE_BYTES, RomanceLanguagePackPolicy.SPANISH_ARCHIVE_SHA256)
        assertManifestCap(frenchArchive, "french", 7_500)
        assertManifestCap(spanishArchive, "spanish", 7_500)

        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        val enabledBeforeDownload = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = IndonesianLanguagePackManager.availableLanguageIds(context)
        assertFalse(Lang.FR.id in unavailable)
        assertFalse(Lang.ES.id in unavailable)
        assertEquals(enabledBeforeDownload, KeyboardLanguagePolicy.normalizeEnabled(
            enabledBeforeDownload, Lang.EN.id, unavailable,
        ))

        assertTrue(RomanceLanguagePackManager.installArchiveForTesting(context, Lang.FR, frenchArchive))
        assertTrue(RomanceLanguagePackManager.isInstalled(context, Lang.FR))
        assertFalse(RomanceLanguagePackManager.isInstalled(context, Lang.ES))
        assertTrue(RomanceLanguagePackManager.installArchiveForTesting(context, Lang.ES, spanishArchive))
        assertTrue(RomanceLanguagePackManager.isInstalled(context, Lang.ES))

        val available = IndonesianLanguagePackManager.availableLanguageIds(context)
        assertTrue(Lang.FR.id in available)
        assertTrue(Lang.ES.id in available)
        assertEquals(enabledBeforeDownload, KeyboardLanguagePolicy.normalizeEnabled(
            enabledBeforeDownload, Lang.EN.id, available,
        ))

        val inactiveEngine = SuggestionEngine.load(context, ArabicDialectSuggestions.empty(), enabledBeforeDownload.toSet())
        assertFalse(inactiveEngine.hasOptionalLanguageSuggestions(Lang.FR))
        assertFalse(inactiveEngine.hasOptionalLanguageSuggestions(Lang.ES))
        val frenchOnlyEngine = SuggestionEngine.load(
            context, ArabicDialectSuggestions.empty(), (enabledBeforeDownload + Lang.FR.id).toSet(),
        )
        assertTrue(frenchOnlyEngine.hasOptionalLanguageSuggestions(Lang.FR))
        assertFalse(frenchOnlyEngine.hasOptionalLanguageSuggestions(Lang.ES))
        val bothActiveEngine = SuggestionEngine.load(
            context, ArabicDialectSuggestions.empty(), (enabledBeforeDownload + listOf(Lang.FR.id, Lang.ES.id)).toSet(),
        )
        assertTrue(bothActiveEngine.hasOptionalLanguageSuggestions(Lang.FR))
        assertTrue(bothActiveEngine.hasOptionalLanguageSuggestions(Lang.ES))

        val french = RomanceLanguagePackManager.readInstalledSuggestionDictionary(context, Lang.FR)
        val spanish = RomanceLanguagePackManager.readInstalledSuggestionDictionary(context, Lang.ES)
        assertNotNull(french)
        assertNotNull(spanish)
        assertTrue(french!!.candidatesForPrefix("suis", 256).contains("suis"))
        assertTrue(french.candidatesForPrefix("mangeaient", 256).contains("mangeaient"))
        assertTrue(spanish!!.candidatesForPrefix("hablais", 256).contains("habláis"))
        assertTrue(spanish.candidatesForPrefix("hablas", 256).contains("hablás"))

        val warmup = SuggestionEngine.loadInitialWarmup(
            context,
            (enabledBeforeDownload + listOf(Lang.FR.id, Lang.ES.id)).toSet(),
        )
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.FR))
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.ES))
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.FR, maxSuggestions = 4).size)
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.ES, maxSuggestions = 4).size)
        listOf(Lang.FR, Lang.ES).forEach { language ->
            val four = warmup.suggest("m", "", enabled = false, language = language, maxSuggestions = 4)
            val seven = warmup.suggest("m", "", enabled = false, language = language, maxSuggestions = 7)
            assertEquals("${language.id} should fill the four-suggestion setting", 4, four.size)
            assertEquals("${language.id} should fill the seven-suggestion setting", 7, seven.size)
            assertTrue("${language.id} results must all match m", seven.all {
                normalizeSuggestionText(it, language).startsWith("m")
            })
        }

        val frenchAdded = KeyboardLanguagePolicy.toggleEnabled(enabledBeforeDownload, Lang.FR.id, Lang.EN.id, available)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id), frenchAdded)
        val spanishAdded = KeyboardLanguagePolicy.toggleEnabled(frenchAdded, Lang.ES.id, Lang.EN.id, available)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id, Lang.ES.id), spanishAdded)
        val frenchTurnedOff = KeyboardLanguagePolicy.toggleEnabled(spanishAdded, Lang.FR.id, Lang.EN.id, available)
        val bothTurnedOff = KeyboardLanguagePolicy.toggleEnabled(frenchTurnedOff, Lang.ES.id, Lang.EN.id, available)
        assertEquals(enabledBeforeDownload, bothTurnedOff)
        assertTrue(Lang.FR.id in IndonesianLanguagePackManager.availableLanguageIds(context))
        assertTrue(Lang.ES.id in IndonesianLanguagePackManager.availableLanguageIds(context))
    }

    @Test
    fun verifiedReplacementSucceedsAndCorruptArchiveCannotDamageInstalledFrenchPack() {
        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        val validArchive = repositoryArchive("french-language-pack.zip")
        assertTrue(RomanceLanguagePackManager.installArchiveForTesting(context, Lang.FR, validArchive))
        assertTrue(RomanceLanguagePackManager.installArchiveForTesting(context, Lang.FR, validArchive))

        val corruptArchive = File(temporaryFolder.root, "corrupt-french.zip")
        val corruptBytes = validArchive.readBytes().also { it[0] = (it[0].toInt() xor 0xff).toByte() }
        corruptArchive.writeBytes(corruptBytes)
        assertFalse(RomanceLanguagePackManager.installArchiveForTesting(context, Lang.FR, corruptArchive))
        assertTrue(RomanceLanguagePackManager.isInstalled(context, Lang.FR))
        val dictionary = RomanceLanguagePackManager.readInstalledSuggestionDictionary(context, Lang.FR)
        assertNotNull(dictionary)
        assertTrue(dictionary!!.candidatesForPrefix("suis", 256).contains("suis"))
    }

    private fun repositoryArchive(name: String): File =
        File(System.getProperty("user.dir"), "../packs/$name").canonicalFile.also {
            assertTrue("Romance pack archive is missing: $it", it.isFile)
        }

    private fun assertArtifact(file: File, expectedBytes: Long, expectedSha256: String) {
        val bytes = file.readBytes()
        assertEquals(expectedBytes, bytes.size.toLong())
        assertEquals(expectedSha256, LanguagePackManifestPolicy.sha256(bytes))
    }

    private fun assertManifestCap(file: File, language: String, expectedBaseLemmas: Int) {
        val manifest = ZipFile(file).use { archive ->
            archive.getInputStream(archive.getEntry(RomanceLanguagePackPolicy.MANIFEST_FILE)).use {
                JSONObject(it.readBytes().toString(Charsets.UTF_8))
            }
        }
        assertEquals(language, manifest.getString("language"))
        assertEquals(expectedBaseLemmas, manifest.getInt("base_lemma_count"))
        assertEquals(expectedBaseLemmas, manifest.getInt("base_lemma_target"))
        assertEquals(RomanceLanguagePackPolicy.MAX_WORD_ENTRIES, manifest.getInt("maximum_suggestion_entries"))
        val totalEntries = manifest.getJSONObject("files")
            .getJSONObject(RomanceLanguagePackPolicy.WORD_FILE).getInt("entries")
        assertTrue(totalEntries >= expectedBaseLemmas)
        assertTrue(totalEntries <= RomanceLanguagePackPolicy.MAX_WORD_ENTRIES)
        assertEquals(totalEntries - expectedBaseLemmas, manifest.getInt("additional_form_count"))
    }

    private class FileBackedMockContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }
}
