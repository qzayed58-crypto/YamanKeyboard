package com.yaman.keyboard.ime

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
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
        val manifestFile = File(root, JapaneseLanguagePackPolicy.MANIFEST_FILE)
        val manifestBytes = manifestFile.readBytes()
        assertEquals(JapaneseLanguagePackPolicy.MANIFEST_BYTES, manifestBytes.size.toLong())
        assertEquals(JapaneseLanguagePackPolicy.MANIFEST_SHA256, sha256(manifestBytes))
        val manifest = LanguagePackManifestPolicy.parse(
            manifestBytes,
            JapaneseLanguagePackPolicy.LANGUAGE_NAME,
            listOf(setOf(
                JapaneseLanguagePackPolicy.WORD_FILE,
                JapaneseLanguagePackPolicy.READINGS_FILE,
                JapaneseLanguagePackPolicy.INDEX_ARCHIVE_FILE,
            )),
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
        val archiveFile = File(root, JapaneseLanguagePackPolicy.INDEX_ARCHIVE_FILE)
        val archiveSpec = manifest.files.getValue(JapaneseLanguagePackPolicy.INDEX_ARCHIVE_FILE)
        val manifestJson = JSONObject(manifestBytes.toString(Charsets.UTF_8))
        val indexMeta = manifestJson.getJSONObject("index_uncompressed")
        val inflectionMeta = manifestJson.getJSONObject("derived_inflections")
        val indexFile = File.createTempFile("yaman-japanese-index-", ".bin")
        indexFile.deleteOnExit()
        val inflateStarted = System.nanoTime()
        val rawDigest = MessageDigest.getInstance("SHA-256")
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { input ->
            FileOutputStream(indexFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    rawDigest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
        val inflateMs = (System.nanoTime() - inflateStarted) / 1_000_000.0
        val actualRawSha = rawDigest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals(JapaneseLanguagePackPolicy.INDEX_ARCHIVE_BYTES, archiveFile.length())
        assertEquals(archiveSpec.bytes, archiveFile.length())
        assertEquals(archiveSpec.sha256, sha256(archiveFile))
        assertEquals(JapaneseLanguagePackPolicy.INDEX_UNCOMPRESSED_BYTES, indexFile.length())
        assertEquals(indexMeta.getLong("bytes"), indexFile.length())
        assertEquals(JapaneseLanguagePackPolicy.INDEX_UNCOMPRESSED_SHA256, actualRawSha)
        assertEquals(indexMeta.getString("sha256"), actualRawSha)
        assertEquals(archiveSpec.entries.toLong(), indexMeta.getLong("records"))

        val licenses = JSONObject(manifestBytes.toString(Charsets.UTF_8)).getJSONObject("licenses")
        JapaneseLanguagePackPolicy.supportFiles.forEach { name ->
            val bytes = File(root, name).readBytes()
            val spec = licenses.getJSONObject(name)
            assertEquals(spec.getLong("bytes"), bytes.size.toLong())
            assertEquals(spec.getString("sha256"), LanguagePackManifestPolicy.sha256(bytes))
        }

        val beforeHeap = usedHeapBytes()
        val openStarted = System.nanoTime()
        val mappedIndex = JapaneseMappedSuggestionIndex.openForTest(indexFile)
        val mmapOpenMs = (System.nanoTime() - openStarted) / 1_000_000.0
        val afterHeap = usedHeapBytes()
        val heapDelta = (afterHeap - beforeHeap).coerceAtLeast(0)

        assertEquals(JapaneseLanguagePackPolicy.WORD_COUNT, words.size)
        assertEquals(JapaneseLanguagePackPolicy.READING_COUNT, readings.size)
        assertEquals(50_000, words.toSet().size)
        assertEquals(58_062, readings.size)
        assertEquals(JapaneseLanguagePackPolicy.INFLECTION_SURFACE_COUNT, inflectionMeta.getInt("surface_forms"))
        assertEquals(JapaneseLanguagePackPolicy.INFLECTION_READING_PAIR_COUNT, inflectionMeta.getInt("reading_word_pairs"))
        assertEquals("contains-at-least-one-kanji", inflectionMeta.getString("surface_script_policy"))
        assertEquals(JapaneseLanguagePackPolicy.INDEX_RECORD_COUNT, archiveSpec.entries)
        assertTrue(words.all(JapaneseScriptPolicy::containsKanji))
        assertTrue(readings.all { JapaneseScriptPolicy.containsKanji(it.word) })
        assertTrue(mappedIndex.suggest("にほ").contains("日本"))
        assertTrue(mappedIndex.suggest("にほん").contains("日本"))
        assertTrue(mappedIndex.suggest("にほんご").contains("日本語"))
        val romajiCandidates = mappedIndex.suggest("m", maxSuggestions = 7)
        assertTrue(romajiCandidates.isNotEmpty())
        assertTrue(romajiCandidates.all { isSuggestionLanguageText(it, Lang.JA) && mappedIndex.matchesInput(it, "m") })
        assertTrue(readings.any { it.reading == "にほん" && it.word == "日本" })
        assertTrue(readings.any { it.reading == "にっぽん" && it.word == "日本" })
        assertFalse(readings.any { SharedSuggestionPolicy.containsBlockedWord(it.word) })

        val engine = SuggestionEngine.defaultForTests(
            mappedJapaneseSuggestionIndex = JapaneseSuggestionIndex.fromMappedForTest(mappedIndex),
        )
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.JA))
        val prefixSuggestions = engine.suggest("にほ", "", enabled = false, language = Lang.JA, maxSuggestions = 7)
        assertTrue(prefixSuggestions.contains("日本"))
        assertTrue(prefixSuggestions.all(JapaneseScriptPolicy::containsKanji))
        assertTrue(prefixSuggestions.size <= 7)
        val learnedStress = readings.asSequence()
            .map(JapaneseReadingRecord::word)
            .distinct()
            .take(1_000)
            .associateWith { 1 }
        assertEquals(1_000, learnedStress.size)
        val prefixes = listOf("に", "にほ", "にほん", "にほんご")
        val learnedTimings = prefixes.map { prefix ->
            repeat(2) { engine.suggest(prefix, "", learned = learnedStress, language = Lang.JA, maxSuggestions = 7) }
            val samples = LongArray(15) {
                System.nanoTime().let { start ->
                    engine.suggest(prefix, "", learned = learnedStress, language = Lang.JA, maxSuggestions = 7)
                    System.nanoTime() - start
                }
            }.sorted()
            "$prefix:${samples[7] / 1_000_000.0}/${samples[14] / 1_000_000.0}"
        }
        val contextFollowers = mapOf("学校" to learnedStress)
        val contextTimings = prefixes.map { prefix ->
            repeat(2) {
                engine.suggest(prefix, "学校", learned = learnedStress, learnedNextWords = contextFollowers, language = Lang.JA, maxSuggestions = 7)
            }
            val samples = LongArray(15) {
                System.nanoTime().let { start ->
                    engine.suggest(prefix, "学校", learned = learnedStress, learnedNextWords = contextFollowers, language = Lang.JA, maxSuggestions = 7)
                    System.nanoTime() - start
                }
            }.sorted()
            "$prefix:${samples[7] / 1_000_000.0}/${samples[14] / 1_000_000.0}"
        }
        val contextResults = engine.suggest(
            "に", "学校", learned = learnedStress, learnedNextWords = contextFollowers, language = Lang.JA, maxSuggestions = 7,
        )
        assertTrue(contextResults.size <= 7)
        val beforeTyping = engine.suggest("", "", enabled = false, language = Lang.JA, maxSuggestions = 4)
        assertEquals(4, beforeTyping.size)
        assertTrue(beforeTyping.all { isSuggestionLanguageText(it, Lang.JA) && JapaneseScriptPolicy.containsKanji(it) })

        println(
            "JPN_PACK_BENCH words=${words.size} reading_pairs=${readings.size} records=${archiveSpec.entries} " +
                "gzip_bytes=${archiveFile.length()} mmap_bytes=${indexFile.length()} gzip_inflate_ms=$inflateMs " +
                "mmap_open_parse_ms=$mmapOpenMs gzip_cold_total_ms=${inflateMs + mmapOpenMs} " +
                "index_heap_delta_bytes=$heapDelta learned_1000_p50/p95_ms=${learnedTimings.joinToString(",")} " +
                "context_1000_p50/p95_ms=${contextTimings.joinToString(",")}",
        )
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun usedHeapBytes(): Long {
        System.gc()
        Thread.sleep(50)
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private fun findRepositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets/${JapaneseLanguagePackPolicy.ASSET_DIRECTORY}/manifest.json").isFile }
        ?: error("Could not locate repository root from ${File(".").canonicalPath}")
}
