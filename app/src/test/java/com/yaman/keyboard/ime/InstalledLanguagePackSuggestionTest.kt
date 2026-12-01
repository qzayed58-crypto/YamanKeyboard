package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InstalledLanguagePackSuggestionTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installedTurkishAndIndonesianPacksFeedSuggestionsAfterActivation() {
        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        installPackFixture(
            directory = TurkishLanguagePackManager.installDirectory(context),
            languageName = "Turkish (standard Türkiye Turkish)",
            manifestFile = TurkishLanguagePackPolicy.MANIFEST_FILE,
            lemmaFile = TurkishLanguagePackPolicy.LEMMA_FILE,
            suggestionFile = TurkishLanguagePackPolicy.SUGGESTIONS_FILE,
            supportFiles = listOf(
                TurkishLanguagePackPolicy.NOTICE_FILE,
                TurkishLanguagePackPolicy.LICENSE_FILE,
                TurkishLanguagePackPolicy.TRMORPH_LICENSE_FILE,
                TurkishLanguagePackPolicy.UNICODE_LICENSE_FILE,
            ),
            lemmas = listOf("kitap"),
            suggestions = listOf("merhaba", "merkez", "merak", "mavi", "mutlu", "mümkün", "müzik"),
        )
        installPackFixture(
            directory = IndonesianLanguagePackManager.installDirectory(context),
            languageName = "Indonesian (Bahasa Indonesia)",
            manifestFile = IndonesianLanguagePackPolicy.MANIFEST_FILE,
            lemmaFile = IndonesianLanguagePackPolicy.LEMMA_FILE,
            suggestionFile = IndonesianLanguagePackPolicy.SUGGESTIONS_FILE,
            supportFiles = listOf(
                IndonesianLanguagePackPolicy.NOTICE_FILE,
                IndonesianLanguagePackPolicy.LICENSE_FILE,
            ),
            lemmas = listOf("buku"),
            suggestions = listOf("buku-buku", "bahasa", "makanan", "makan", "malam", "main", "mata", "mereka", "mau"),
        )

        assertTrue(TurkishLanguagePackManager.isInstalled(context))
        assertTrue(IndonesianLanguagePackManager.isInstalled(context))
        val available = IndonesianLanguagePackManager.availableLanguageIds(context)
        var enabled = listOf(Lang.EN.id, Lang.AR.id)
        enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.TR.id, Lang.EN.id, available)
        enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ID.id, Lang.EN.id, available)
        assertTrue(enabled.contains(Lang.TR.id))
        assertTrue(enabled.contains(Lang.ID.id))

        val inactiveWarmup = SuggestionEngine.loadInitialWarmup(context, setOf(Lang.EN.id, Lang.AR.id))
        assertTrue("Installed optional packs must not load before activation", !inactiveWarmup.hasOptionalLanguageSuggestions(Lang.TR))
        assertTrue("Installed optional packs must not load before activation", !inactiveWarmup.hasOptionalLanguageSuggestions(Lang.ID))

        val warmup = SuggestionEngine.loadInitialWarmup(context, enabled.toSet())
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.TR))
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.ID))
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.TR, maxSuggestions = 4).size)
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.ID, maxSuggestions = 4).size)

        val turkishFour = warmup.suggest("m", "", enabled = false, language = Lang.TR, maxSuggestions = 4)
        val turkishSeven = warmup.suggest("m", "", enabled = false, language = Lang.TR, maxSuggestions = 7)
        val indonesianFour = warmup.suggest("m", "", enabled = false, language = Lang.ID, maxSuggestions = 4)
        val indonesianSeven = warmup.suggest("m", "", enabled = false, language = Lang.ID, maxSuggestions = 7)
        assertEquals(4, turkishFour.size)
        assertEquals(7, turkishSeven.size)
        assertEquals(4, indonesianFour.size)
        assertEquals(7, indonesianSeven.size)
        assertTrue(turkishSeven.all { it.startsWith("m", ignoreCase = true) })
        assertTrue(indonesianSeven.all { it.startsWith("m", ignoreCase = true) })
        val turkishMe = warmup.suggest("me", "", enabled = false, language = Lang.TR, maxSuggestions = 7).toSet()
        val turkishMer = warmup.suggest("mer", "", enabled = false, language = Lang.TR, maxSuggestions = 7).toSet()
        assertTrue("Narrower prefixes must retain only matching Turkish candidates", turkishMe.containsAll(turkishMer))

        val engine = SuggestionEngine.load(context, ArabicDialectSuggestions.empty(), enabled.toSet())
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.TR))
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ID))
        assertTrue(engine.suggest("th", "", enabled = false, language = Lang.EN).isNotEmpty())
        assertEquals(
            listOf("merhaba", "merkez", "merak"),
            engine.suggest(
                "mer", "", enabled = false, language = Lang.TR, maxSuggestions = 7,
                personalChinesePinyinWords = listOf("马上"),
            ),
        )
        assertEquals(
            listOf("buku-buku"),
            engine.suggest(
                "buku-", "", enabled = false, language = Lang.ID, maxSuggestions = 7,
                personalChinesePinyinWords = listOf("马上"),
            ),
        )
    }

    private fun installPackFixture(
        directory: File,
        languageName: String,
        manifestFile: String,
        lemmaFile: String,
        suggestionFile: String,
        supportFiles: List<String>,
        lemmas: List<String>,
        suggestions: List<String>,
    ) {
        assertTrue("Could not create fixture directory", directory.mkdirs())
        val lemmaBytes = wordFileBytes(lemmas)
        val suggestionBytes = wordFileBytes(suggestions)
        File(directory, lemmaFile).writeBytes(lemmaBytes)
        File(directory, suggestionFile).writeBytes(suggestionBytes)

        val files = JSONObject()
            .put(lemmaFile, fileSpec(lemmas.size, lemmaBytes))
            .put(suggestionFile, fileSpec(suggestions.size, suggestionBytes))
        File(directory, manifestFile).writeText(
            JSONObject().put("language", languageName).put("files", files).toString(),
            Charsets.UTF_8,
        )
        supportFiles.forEach { File(directory, it).writeText("test fixture\n", Charsets.UTF_8) }
    }

    private fun wordFileBytes(words: List<String>): ByteArray =
        (words.joinToString("\n", postfix = "\n")).toByteArray(Charsets.UTF_8)

    private fun fileSpec(entries: Int, bytes: ByteArray): JSONObject = JSONObject()
        .put("entries", entries)
        .put("bytes", bytes.size)
        .put("sha256", LanguagePackManifestPolicy.sha256(bytes))

    private class FileBackedMockContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }
}
