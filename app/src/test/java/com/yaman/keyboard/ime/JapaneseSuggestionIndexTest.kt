package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class JapaneseSuggestionIndexTest {
    private val records = listOf(
        JapaneseReadingRecord("にほん", "日本"),
        JapaneseReadingRecord("にほん", "日本語"),
        JapaneseReadingRecord("にほんご", "日本語"),
        JapaneseReadingRecord("たべない", "食べない"),
        JapaneseReadingRecord("ニホン", "日本"),
        JapaneseReadingRecord("ねこ", "猫"),
        JapaneseReadingRecord("かな", "かな"),
        JapaneseReadingRecord("まつ", "松"),
        JapaneseReadingRecord("め", "目"),
        JapaneseReadingRecord("もり", "森"),
        JapaneseReadingRecord("みず", "水"),
        JapaneseReadingRecord("しんじゅく", "新宿"),
        JapaneseReadingRecord("しんあい", "親愛"),
        JapaneseReadingRecord("nihon", "Nihon"),
    )

    @Test fun mapsHiraganaPrefixesToAttestedKanjiForms() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(listOf("日本", "日本語"), index.suggest("にほ", maxSuggestions = 5))
        assertEquals(listOf("猫"), index.suggest("ねこ"))
        assertTrue(index.suggest("かな", learned = mapOf("かな" to 100)).isEmpty())
        assertTrue(index.suggest("abc").isEmpty())
    }

    @Test fun romajiPrefixesStartAtTheFirstLetterAndNarrowToWholeDictionaryWords() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(listOf("松", "目", "森", "水"), index.suggest("m", maxSuggestions = 7))
        assertEquals(listOf("目"), index.suggest("me", maxSuggestions = 7))
        assertEquals(listOf("森"), index.suggest("mo", maxSuggestions = 7))
        assertEquals(listOf("新宿", "親愛"), index.suggest("sh", maxSuggestions = 7))
        assertEquals(listOf("新宿"), index.suggest("shinj", maxSuggestions = 7))
        assertTrue(index.suggest("し").contains("新宿"))
        assertTrue(index.suggest("m").all { isSuggestionLanguageText(it, Lang.JA) })
    }

    @Test fun candidatePrefixMatchingAcceptsKanaAndRomajiQueries() {
        val index = JapaneseSuggestionIndex(records)
        assertTrue(index.matchesInput("日本", "にほ"))
        assertTrue(index.matchesInput("松", "m"))
        assertTrue(index.matchesInput("目", "me"))
        assertTrue(index.matchesInput("新宿", "shinj"))
        assertFalse(index.matchesInput("猫", "にほ"))
        assertFalse(index.matchesInput("松", "me"))
    }

    @Test fun ranksLearnedChoicesAndHonorsSuppression() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(
            listOf("日本語", "日本"),
            index.suggest("にほ", learned = mapOf("日本語" to 4)),
        )
        assertEquals(
            listOf("日本語"),
            index.suggest("にほ", maxSuggestions = 7, suppressedCandidates = setOf("日本")),
        )
        assertEquals(
            listOf("森", "松", "目"),
            index.suggest("m", maxSuggestions = 3, learned = mapOf("森" to 4)),
        )
        assertEquals("食べない", index.suggest("tabenai", maxSuggestions = 1, learned = mapOf("食べない" to 4)).first())
    }

    @Test fun validatesJapaneseMixedScriptsAndReadings() {
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("日本語"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("ひらがな"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("カタカナ"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("猫カフェ"))
        assertTrue(JapaneseScriptPolicy.containsKanji("食べない"))
        assertFalse(JapaneseScriptPolicy.containsKanji("かな"))
        assertFalse(JapaneseScriptPolicy.isJapaneseWord("Nihon"))
        assertFalse(JapaneseScriptPolicy.isJapaneseWord("日本語!"))
        assertEquals("ねこ", JapaneseScriptPolicy.normalizeReading("ネコ"))
        assertTrue(JapaneseScriptPolicy.isHiraganaReading("ねこー"))
        assertFalse(JapaneseScriptPolicy.isHiraganaReading("猫"))
        assertEquals("shinjuku", JapaneseRomajiTransliterator.romanize("しんじゅく"))
        assertEquals("gakkou", JapaneseRomajiTransliterator.romanize("がっこう"))
        assertEquals("shin'ai", JapaneseRomajiTransliterator.romanize("しんあい"))
    }

    @Test fun mappedIndexMatchesListParityAndKeepsSourceOrderForTies() {
        val expected = JapaneseSuggestionIndex(records)
        val mapped = JapaneseMappedSuggestionIndex.openForTest(binary(records))
        listOf("にほ", "m", "me", "sh", "shinj").forEach { prefix ->
            assertEquals(expected.suggest(prefix, maxSuggestions = 5), mapped.suggest(prefix, maxSuggestions = 5))
        }
        assertEquals(expected.suggest("にほ", learned = mapOf("日本語" to 3)), mapped.suggest("にほ", learned = mapOf("日本語" to 3)))
        assertEquals(expected.suggest("m", learned = mapOf("森" to 3)), mapped.suggest("m", learned = mapOf("森" to 3)))
        assertEquals(expected.topCandidates(7), mapped.topCandidates(7))
        assertEquals(expected.matchesInput("日本", "にほ"), mapped.matchesInput("日本", "にほ"))
        assertEquals(expected.matchesInput("松", "m"), mapped.matchesInput("松", "m"))
        assertEquals(expected.matchesInput("新宿", "shinj"), mapped.matchesInput("新宿", "shinj"))
        assertEquals(expected.matchesInput("猫", "にほ"), mapped.matchesInput("猫", "にほ"))
    }

    @Test fun wordHashCollisionsAreVerifiedAgainstTheFullWord() {
        // These two Kanji strings share the same 32-bit FNV-1a hash (92d86d13).
        val collisionIndex = JapaneseMappedSuggestionIndex.openForTest(
            binary(
                listOf(
                    JapaneseReadingRecord("ねこ", "持科"),
                    JapaneseReadingRecord("ねこ", "気界春使"),
                ),
            ),
        )
        assertTrue(collisionIndex.matchesInput("持科", "ne"))
        assertTrue(collisionIndex.matchesInput("気界春使", "ne"))
        assertFalse(collisionIndex.matchesInput("持科", "i"))
    }

    @Test fun bundledInflectionsAreSearchableAndPrefixLookupCostIsMeasured() {
        val file = File("src/main/assets/language_packs/japanese/suggestions.bin.gz")
        assertTrue("Bundled Japanese index not found: ${file.absolutePath}", file.isFile)
        System.gc()
        val runtime = Runtime.getRuntime()
        val heapBefore = runtime.totalMemory() - runtime.freeMemory()
        val openStarted = System.nanoTime()
        val uncompressedFile = File.createTempFile("yaman-japanese-benchmark-", ".bin")
        uncompressedFile.deleteOnExit()
        GZIPInputStream(file.inputStream()).use { input ->
            uncompressedFile.outputStream().use { output -> input.copyTo(output) }
        }
        val source = FileInputStream(uncompressedFile).channel.use { it.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, uncompressedFile.length()) }
        val index = JapaneseMappedSuggestionIndex.openForTest(source)
        val openMillis = (System.nanoTime() - openStarted) / 1_000_000.0
        System.gc()
        val indexHeapAfter = runtime.totalMemory() - runtime.freeMemory()

        assertTrue(index.suggest("tabenai").contains("食べない"))
        assertTrue(index.suggest("kakimasu").contains("書きます"))
        assertTrue(index.suggest("tabeteimasu").contains("食べています"))
        val learned = mapOf("食べない" to 5, "食べています" to 4, "書きます" to 3)
        assertEquals("食べない", index.suggest("t", maxSuggestions = 64, learned = learned).first())

        val contextStarted = System.nanoTime()
        val engine = SuggestionEngine.defaultForTests(
            mappedJapaneseSuggestionIndex = JapaneseSuggestionIndex.fromMappedForTest(index),
        )
        val contextNext = mapOf("学校" to mapOf("食べています" to 8, "書きます" to 5))
        val contextRecent = mapOf("学校" to listOf("食べています", "書きます"))
        val contextSetupMillis = (System.nanoTime() - contextStarted) / 1_000_000.0
        val contextual = engine.suggest(
            prefix = "t",
            beforeWord = "学校",
            learned = learned,
            enabled = true,
            learnedNextWords = contextNext,
            language = Lang.JA,
            learnedRecentNextWords = contextRecent,
            maxSuggestions = 7,
        )
        assertEquals("食べています", contextual.first())
        assertTrue(contextual.all(JapaneseScriptPolicy::containsKanji))

        val prefixes = listOf("あ", "に", "にほ", "にほん", "s", "t", "ta", "tab", "tabe", "taben", "tabenai", "k", "ka", "kak", "kaki", "kakimasu", "sh", "shi", "shin", "shinj", "shinjuku")
        val timings = mutableListOf<String>()
        for (prefix in prefixes) {
            repeat(3) { index.suggest(prefix, maxSuggestions = 64) }
            val samples = LongArray(40) { System.nanoTime().let { start -> index.suggest(prefix, maxSuggestions = 64); System.nanoTime() - start } }.sorted()
            timings += "$prefix:${samples[20] / 1_000_000.0}/${samples[37] / 1_000_000.0}"
        }
        val learnedTimings = listOf("s", "t", "ta", "tab", "tabe").map { prefix ->
            repeat(2) { index.suggest(prefix, maxSuggestions = 64, learned = learned) }
            val samples = LongArray(8) { System.nanoTime().let { start -> index.suggest(prefix, maxSuggestions = 64, learned = learned); System.nanoTime() - start } }.sorted()
            "$prefix:${samples[4] / 1_000_000.0}/${samples[7] / 1_000_000.0}"
        }
        val contextPrefixes = listOf("に", "にほ", "にほん", "t", "ta", "tab", "tabe", "k", "ka", "kak", "kaki", "sh", "shin", "shinj")
        val contextTimings = contextPrefixes.map { prefix ->
            repeat(3) {
                engine.suggest(prefix, "学校", learned, enabled = true, learnedNextWords = contextNext,
                    language = Lang.JA, learnedRecentNextWords = contextRecent, maxSuggestions = 7)
            }
            val samples = LongArray(40) {
                System.nanoTime().let { start ->
                    engine.suggest(prefix, "学校", learned, enabled = true, learnedNextWords = contextNext,
                        language = Lang.JA, learnedRecentNextWords = contextRecent, maxSuggestions = 7)
                    System.nanoTime() - start
                }
            }.sorted()
            "$prefix:${samples[20] / 1_000_000.0}/${samples[37] / 1_000_000.0}"
        }
        System.gc()
        val heapAfter = runtime.totalMemory() - runtime.freeMemory()
        println("JPN_INDEX_BENCH compressed_bytes=${file.length()} uncompressed_bytes=${uncompressedFile.length()} open_ms=$openMillis context_engine_setup_ms=$contextSetupMillis index_heap_delta=${indexHeapAfter - heapBefore}B context_heap_delta=${heapAfter - indexHeapAfter}B p50/p95_ms=${timings.joinToString(",")} learned_p50/p95_ms=${learnedTimings.joinToString(",")} learned_context_p50/p95_ms=${contextTimings.joinToString(",")}")
    }

    private fun binary(records: List<JapaneseReadingRecord>): ByteBuffer {
        val magic = byteArrayOf(89, 75, 74, 80, 78, 88, 49, 0)
        val rows = records.map {
            Triple(
                it.reading.toByteArray(StandardCharsets.UTF_8),
                it.word.toByteArray(StandardCharsets.UTF_8),
                JapaneseRomajiTransliterator.romanize(it.reading).toByteArray(StandardCharsets.US_ASCII),
            )
        }
        val payload = ByteBuffer.allocate(rows.sumOf { 6 + it.first.size + it.second.size + it.third.size })
            .order(ByteOrder.LITTLE_ENDIAN)
        rows.forEach { (reading, word, romaji) ->
            payload.putShort(reading.size.toShort()).putShort(word.size.toShort()).putShort(romaji.size.toShort())
                .put(reading).put(word).put(romaji)
        }
        val kanaPostings = linkedMapOf<String, MutableList<Int>>()
        val romajiPostings = linkedMapOf<String, MutableList<Int>>()
        records.forEachIndexed { id, record ->
            val normalized = JapaneseScriptPolicy.normalizeReading(record.reading)
            val kanaPoints = normalized.codePointCount(0, normalized.length)
            for (length in 1..minOf(3, kanaPoints)) {
                val key = normalized.substring(0, normalized.offsetByCodePoints(0, length))
                kanaPostings.getOrPut(key) { mutableListOf() }.add(id)
            }
            val romanized = JapaneseRomajiTransliterator.romanize(record.reading)
            for (length in 1..minOf(4, romanized.length)) {
                romajiPostings.getOrPut(romanized.take(length)) { mutableListOf() }.add(id)
            }
        }
        fun encodePostings(postings: Map<String, List<Int>>): ByteBuffer {
            val result = ByteBuffer.allocate(postings.entries.sumOf { (key, ids) -> 6 + key.toByteArray().size + ids.size * 5 })
                .order(ByteOrder.LITTLE_ENDIAN)
            postings.forEach { (key, ids) ->
                val bytes = key.toByteArray(StandardCharsets.UTF_8)
                result.putShort(bytes.size.toShort()).putInt(ids.size).put(bytes)
                var previous = 0
                ids.forEach { id ->
                    var delta = id - previous
                    previous = id
                    while (delta >= 0x80) {
                        result.put(((delta and 0x7f) or 0x80).toByte())
                        delta = delta ushr 7
                    }
                    result.put(delta.toByte())
                }
            }
            return result.flip() as ByteBuffer
        }
        val kana = encodePostings(kanaPostings)
        val romaji = encodePostings(romajiPostings)
        val kanaBytes = kana.array().copyOf(kana.limit())
        val romajiBytes = romaji.array().copyOf(romaji.limit())
        return ByteBuffer.allocate(28 + payload.capacity() + kanaBytes.size + romajiBytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(magic).putInt(4).putInt(records.size).putInt(payload.capacity())
            .putInt(kanaPostings.size).putInt(romajiPostings.size)
            .put(payload.array()).put(kanaBytes).put(romajiBytes).flip() as ByteBuffer
    }
}
