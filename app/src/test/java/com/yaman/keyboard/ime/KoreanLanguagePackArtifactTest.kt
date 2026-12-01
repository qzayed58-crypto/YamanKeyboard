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

class KoreanLanguagePackArtifactTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test fun repositoryArchivePassesTheInstallerChecksAndFeedsAllHangulSuggestions() {
        val archiveFile = File(System.getProperty("user.dir"), "../packs/korean-language-pack.zip").canonicalFile
        assertTrue("Korean language pack archive is missing: $archiveFile", archiveFile.isFile)
        val archiveBytes = archiveFile.readBytes()
        assertEquals(KoreanLanguagePackPolicy.ARCHIVE_BYTES, archiveBytes.size.toLong())
        assertEquals(KoreanLanguagePackPolicy.ARCHIVE_SHA256, LanguagePackManifestPolicy.sha256(archiveBytes))

        val context = FileBackedMockContext(temporaryFolder.newFolder("files"))
        val directory = KoreanLanguagePackManager.installDirectory(context)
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

        assertEquals(KoreanLanguagePackPolicy.entryNames, extracted)
        assertTrue(KoreanLanguagePackManager.isInstalled(context))
        assertTrue(Lang.KO.id in IndonesianLanguagePackManager.availableLanguageIds(context))
        val suggestions = KoreanLanguagePackManager.readInstalledSuggestions(context)
        assertEquals(KoreanLanguagePackPolicy.WORD_COUNT, suggestions.size)
        assertTrue(suggestions.all { isLearnableSuggestionWord(it, Lang.KO) })
        assertEquals("하다", suggestions.first())
        assertTrue(suggestions.contains("한국"))

        val engine = SuggestionEngine.load(context, ArabicDialectSuggestions.empty(), setOf(Lang.KO.id))
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.KO))
        assertTrue(engine.suggest("한", "", enabled = false, language = Lang.KO).contains("한국"))

        val warmup = SuggestionEngine.loadInitialWarmup(context, setOf(Lang.KO.id))
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.KO))
        assertEquals(4, warmup.suggest("", "", enabled = false, language = Lang.KO, maxSuggestions = 4).size)
        assertEquals(4, warmup.suggest("한", "", enabled = false, language = Lang.KO, maxSuggestions = 4).size)
        assertEquals(7, warmup.suggest("한", "", enabled = false, language = Lang.KO, maxSuggestions = 7).size)
    }

    private class FileBackedMockContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }
}
