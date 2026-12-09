package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class JapaneseSuggestionIndexTest {
    private val records = listOf(
        JapaneseReadingRecord("にほん", "日本"),
        JapaneseReadingRecord("にほん", "日本語"),
        JapaneseReadingRecord("にほんご", "日本語"),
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
    }

    @Test fun validatesJapaneseMixedScriptsAndReadings() {
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("日本語"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("ひらがな"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("カタカナ"))
        assertTrue(JapaneseScriptPolicy.isJapaneseWord("猫カフェ"))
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
            val first = JapaneseScriptPolicy.normalizeReading(record.reading).codePointAt(0)
            val key = String(Character.toChars(first))
            kanaPostings.getOrPut(key) { mutableListOf() }.add(id)
            val romanizedFirst = JapaneseRomajiTransliterator.romanize(record.reading).first().toString()
            romajiPostings.getOrPut(romanizedFirst) { mutableListOf() }.add(id)
        }
        fun encodePostings(postings: Map<String, List<Int>>): ByteBuffer {
            val result = ByteBuffer.allocate(postings.entries.sumOf { (key, ids) -> 6 + key.toByteArray().size + ids.size * 4 })
                .order(ByteOrder.LITTLE_ENDIAN)
            postings.forEach { (key, ids) ->
                val bytes = key.toByteArray(StandardCharsets.UTF_8)
                result.putShort(bytes.size.toShort()).putInt(ids.size).put(bytes)
                ids.forEach(result::putInt)
            }
            return result.flip() as ByteBuffer
        }
        val kana = encodePostings(kanaPostings)
        val romaji = encodePostings(romajiPostings)
        return ByteBuffer.allocate(28 + payload.capacity() + kana.capacity() + romaji.capacity())
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(magic).putInt(2).putInt(records.size).putInt(payload.capacity())
            .putInt(kanaPostings.size).putInt(romajiPostings.size)
            .put(payload.array()).put(kana.array()).put(romaji.array()).flip() as ByteBuffer
    }
}
