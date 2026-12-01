package com.yaman.keyboard.ime

import android.content.Context
import android.content.ContextWrapper
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JapaneseLanguagePackArtifactTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test fun repositoryArchivePassesInstallerChecksAndFeedsJapaneseRomajiSuggestions() {
        val archiveFile = File(System.getProperty("user.dir"), "../packs/japanese-language-pack.zip").canonicalFile
        assertTrue("Japanese language pack archive is missing: $archiveFile", archiveFile.isFile)
        val archiveBytes = archiveFile.readBytes()
        assertEquals(JapaneseLanguagePackPolicy.ARCHIVE_BYTES, archiveBytes.size.toLong())
        assertEquals(JapaneseLanguagePackPolicy.ARCHIVE_SHA256, LanguagePackManifestPolicy.sha256(archiveBytes))

        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        val directory = JapaneseLanguagePackManager.installDirectory(context)
        assertTrue(directory.mkdirs())
        val extracted = linkedSetOf<String>()
        ZipInputStream(archiveBytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                File(directory, entry.name).writeBytes(output.toByteArray())
                extracted += entry.name
                zip.closeEntry()
            }
        }

        assertEquals(JapaneseLanguagePackPolicy.entryNames, extracted)
        assertTrue(JapaneseLanguagePackManager.isInstalled(context))
        assertTrue(Lang.JA.id in KoreanLanguagePackManager.availableLanguageIds(context))
        val readings = JapaneseLanguagePackManager.readInstalledReadings(context)
        assertTrue(readings.size > 20_000)
        assertTrue(readings.all { JapaneseScriptPolicy.isHiraganaReading(it.reading) && isLearnableSuggestionWord(it.word, Lang.JA) })
        assertTrue(readings.any { it.reading == "にほん" && it.word == "日本" })
        assertTrue(readings.any { it.reading == "にっぽん" && it.word == "日本" })

        val engine = SuggestionEngine.load(context, ArabicDialectSuggestions.empty(), setOf(Lang.JA.id))
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.JA))
        assertTrue(engine.suggest("にほ", "", enabled = false, language = Lang.JA).contains("日本"))

        val warmup = SuggestionEngine.loadInitialWarmup(context, setOf(Lang.JA.id))
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.JA))
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.JA, maxSuggestions = 4).size)
        assertEquals(4, warmup.suggest("に", "", enabled = false, language = Lang.JA, maxSuggestions = 4).size)
        assertEquals(7, warmup.suggest("に", "", enabled = false, language = Lang.JA, maxSuggestions = 7).size)
    }

    private class FileBackedMockContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }
}
