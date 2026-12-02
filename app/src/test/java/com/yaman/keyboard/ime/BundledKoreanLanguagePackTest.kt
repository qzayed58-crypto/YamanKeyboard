package com.yaman.keyboard.ime

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledKoreanLanguagePackTest {
    @Test
    fun bundledKoreanPackIsVerifiedAndFeedsImmediateHangulSuggestions() {
        val repositoryRoot = findRepositoryRoot()
        val root = File(repositoryRoot, "app/src/main/assets/${KoreanLanguagePackPolicy.ASSET_DIRECTORY}")
        val manifestBytes = File(root, KoreanLanguagePackPolicy.MANIFEST_FILE).readBytes()
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            KoreanLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(KoreanLanguagePackPolicy.WORD_FILE, "suggestions.bin")),
        )
        val words = LanguagePackManifestPolicy.verifyWordFile(
            File(root, KoreanLanguagePackPolicy.WORD_FILE).readBytes(),
            manifest.files.getValue(KoreanLanguagePackPolicy.WORD_FILE),
            Lang.KO,
        )
        val binaryIndex = File(root, "suggestions.bin").readBytes()
        val binarySpec = manifest.files.getValue("suggestions.bin")
        val mappedIndex = MappedWordPrefixIndex.openForTest(ByteBuffer.wrap(binaryIndex), Lang.KO)
        val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
        setOf(KoreanLanguagePackPolicy.NOTICE_FILE, KoreanLanguagePackPolicy.SOURCE_README_FILE,
            KoreanLanguagePackPolicy.LICENSE_FILE).forEach { name ->
            val bytes = File(root, name).readBytes()
            val spec = licenses.getJSONObject(name)
            assertEquals(spec.getLong("bytes"), bytes.size.toLong())
            assertEquals(spec.getString("sha256"), LanguagePackManifestPolicy.sha256(bytes))
        }

        assertEquals(KoreanLanguagePackPolicy.WORD_COUNT, words.size)
        assertEquals(binarySpec.entries, words.size)
        assertEquals(binarySpec.bytes, binaryIndex.size.toLong())
        assertEquals(binarySpec.sha256, LanguagePackManifestPolicy.sha256(binaryIndex))
        val mappedSuggestions = mappedIndex.candidatesForPrefix("안녕").take(7).toList()
        assertTrue(mappedSuggestions.isNotEmpty())
        assertTrue(mappedSuggestions.all { normalizeSuggestionText(it, Lang.KO).startsWith(normalizeSuggestionText("안녕", Lang.KO)) })
        assertFalse(words.any(SharedSuggestionPolicy::containsBlockedWord))
        val engine = SuggestionEngine.defaultForTests(koreanWords = words)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.KO))
        listOf(4, 7).forEach { limit ->
            val candidates = engine.suggest("안", "", enabled = false, language = Lang.KO, maxSuggestions = limit)
            assertEquals("Korean must return $limit bundled Hangul candidates", limit, candidates.size)
            assertTrue(candidates.all { it.startsWith("안") })
            assertTrue(candidates.all { isSuggestionLanguageText(it, Lang.KO) })
        }
        val beforeTyping = engine.suggest("", "", enabled = false, language = Lang.KO, maxSuggestions = 4)
        assertEquals(4, beforeTyping.size)
        assertTrue(beforeTyping.all { isSuggestionLanguageText(it, Lang.KO) })
    }

    private fun findRepositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets/${KoreanLanguagePackPolicy.ASSET_DIRECTORY}/manifest.json").isFile }
        ?: error("Could not locate repository root from ${File(".").canonicalPath}")
}
