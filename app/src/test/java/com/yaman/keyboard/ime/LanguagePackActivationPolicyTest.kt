package com.yaman.keyboard.ime

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguagePackActivationPolicyTest {
    @Test
    fun onlyArabicAndEnglishAreActiveByDefaultAndAllSevenOptionalLanguagesAreAvailable() {
        assertEquals(listOf(Lang.EN.id, Lang.AR.id), KeyboardPreferences().enabledKeyboardLanguages)
        assertEquals(Lang.builtInLanguageIds, KeyboardLanguageAvailability.availableLanguageIds())
        assertEquals(7, LanguagePackActivationPolicy.optionalLanguageIds.size)
    }

    @Test
    fun bundledLanguagesRemainAvailableOfflineAndCanMoveBetweenGroupsWithOneToggle() {
        val current = listOf(Lang.EN.id, Lang.AR.id)
        // The prebuilt local indexes are inspected here independently of when the IME opens them.
        val engine = loadAllBundledOptionalIndexes(repositoryRoot())
        assertTrue(LanguagePackActivationPolicy.optionalLanguageIds.all { engine.hasOptionalLanguageSuggestions(Lang.fromId(it)) })
        val groupsBefore = LanguagePackActivationPolicy.groups(current, Lang.builtInLanguageIds)
        assertEquals(current, groupsBefore.activeIds)
        assertEquals(LanguagePackActivationPolicy.optionalLanguageIds, groupsBefore.availableIds)

        val prefixes = listOf(
            Lang.TR to "mer",
            Lang.ID to "kam",
            Lang.ZH to "ni",
            Lang.KO to "안녕",
            Lang.JA to "にほ",
            Lang.FR to "bon",
            Lang.ES to "a",
        )
        val firstResults = prefixes.associate { (language, prefix) ->
            val candidates = engine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7)
            assertTrue("Expected immediate bundled candidates for $language", candidates.isNotEmpty())
            assertTrue("$language must respect the seven-item cap", candidates.size <= 7)
            assertTrue("Unexpected script in $language bundled results", candidates.all { isSuggestionLanguageText(it, language) })
            // ZH and JA accept Pinyin/kana readings but may return Han-character spellings.
            if (language != Lang.ZH && language != Lang.JA) {
                assertTrue("$language suggestions must match their typed prefix", candidates.all {
                    suggestionIdentityKey(it, language).startsWith(normalizeSuggestionText(prefix, language))
                })
            }
            language to candidates
        }

        val activated = KeyboardLanguagePolicy.toggleEnabled(current, Lang.FR.id, Lang.EN.id)
        assertTrue(Lang.FR.id in activated)
        val groupsAfterEnable = LanguagePackActivationPolicy.groups(activated, Lang.builtInLanguageIds)
        assertTrue(Lang.FR.id in groupsAfterEnable.activeIds)
        assertFalse(Lang.FR.id in groupsAfterEnable.availableIds)
        // Toggling changes only the active list; the bundled index and its candidates remain intact.
        prefixes.forEach { (language, prefix) ->
            assertEquals(
                firstResults.getValue(language),
                engine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7),
            )
        }
        val disabled = KeyboardLanguagePolicy.toggleEnabled(activated, Lang.FR.id, Lang.EN.id)
        val groupsAfterDisable = LanguagePackActivationPolicy.groups(disabled, Lang.builtInLanguageIds)
        assertEquals(current, groupsAfterDisable.activeIds)
        assertEquals(LanguagePackActivationPolicy.optionalLanguageIds, groupsAfterDisable.availableIds)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.FR))
    }

    private fun loadAllBundledOptionalIndexes(root: File): SuggestionEngine {
        fun asset(relativePath: String) = File(root, "app/src/main/assets/$relativePath")
        val turkish = MappedWordPrefixIndex.openForTest(ByteBuffer.wrap(asset("language_packs/turkish/suggestions.bin").readBytes()), Lang.TR)
        val indonesian = MappedWordPrefixIndex.openForTest(ByteBuffer.wrap(asset("language_packs/indonesian/suggestions.bin").readBytes()), Lang.ID)
        val chinese = ChinesePinyinBinaryReader.fromBuffer(ByteBuffer.wrap(asset("language_packs/chinese/chinese_pinyin.bin").readBytes()))
        val korean = MappedWordPrefixIndex.openForTest(ByteBuffer.wrap(asset("language_packs/korean/suggestions.bin").readBytes()), Lang.KO)
        val japaneseIndexBytes = GZIPInputStream(asset("language_packs/japanese/suggestions.bin.gz").inputStream()).use { it.readBytes() }
        val japaneseMapped = JapaneseMappedSuggestionIndex.openForTest(ByteBuffer.wrap(japaneseIndexBytes))
        val japanese = JapaneseSuggestionIndex.fromMappedForTest(japaneseMapped)

        fun romanceDictionary(language: Lang): RomanceSuggestionDictionary {
            val directory = File(root, "app/src/main/assets/${RomanceLanguagePackPolicy.assetDirectory(language)}")
            val manifest = LanguagePackManifestPolicy.parse(
                File(directory, RomanceLanguagePackPolicy.MANIFEST_FILE).readBytes(),
                RomanceLanguagePackPolicy.manifestLanguage(language),
                listOf(RomanceLanguagePackPolicy.manifestDataNames(language)),
            )
            val wordCount = manifest.files.getValue(RomanceLanguagePackPolicy.WORD_FILE).entries
            return RomanceSuggestionDictionary.open(directory, language, wordCount)
        }

        return SuggestionEngine.defaultForTests(
            mappedChinesePinyinReader = chinese,
            mappedJapaneseSuggestionIndex = japanese,
            turkishMappedIndex = turkish,
            indonesianMappedIndex = indonesian,
            koreanMappedIndex = korean,
            frenchDictionary = romanceDictionary(Lang.FR),
            spanishDictionary = romanceDictionary(Lang.ES),
        )
    }

    private fun repositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull {
            File(it, "app/src/main/assets/language_packs/chinese/chinese_pinyin.bin").isFile &&
                File(it, "app/src/main/assets/language_packs/french/suggestion_index.bin").isFile
        }
        ?: error("Could not locate bundled language assets")
}
