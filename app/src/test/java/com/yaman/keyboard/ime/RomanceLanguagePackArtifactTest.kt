package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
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
        private val preferences = InMemorySharedPreferences()

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = preferences
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = linkedMapOf<String, Any>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues?.toMutableSet()
        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = key in values
        override fun edit(): SharedPreferences.Editor = InMemoryEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class InMemoryEditor : SharedPreferences.Editor {
            private val updates = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
                put(key, values?.toMutableSet())
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value)
            override fun remove(key: String?): SharedPreferences.Editor = put(key, null)
            override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }

            private fun put(key: String?, value: Any?): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun commit(): Boolean {
                if (clearRequested) values.clear()
                updates.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                return true
            }

            override fun apply() { commit() }
        }
    }
}
