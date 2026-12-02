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
        JapaneseReadingRecord("nihon", "Nihon"),
    )

    @Test fun mapsHiraganaPrefixesToAttestedKanjiForms() {
        val index = JapaneseSuggestionIndex(records)
        assertEquals(listOf("日本", "日本語"), index.suggest("にほ", maxSuggestions = 5))
        assertEquals(listOf("猫"), index.suggest("ねこ"))
        assertTrue(index.suggest("n").isEmpty())
        assertTrue(index.suggest("abc").isEmpty())
    }

    @Test fun candidatePrefixMatchingUsesTheJapaneseReading() {
        val index = JapaneseSuggestionIndex(records)
        assertTrue(index.matchesInput("日本", "にほ"))
        assertFalse(index.matchesInput("猫", "にほ"))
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
    }

    @Test fun mappedIndexMatchesListParityAndKeepsSourceOrderForTies() {
        val expected = JapaneseSuggestionIndex(records)
        val mapped = JapaneseMappedSuggestionIndex.openForTest(binary(records))
        assertEquals(expected.suggest("にほ", maxSuggestions = 5), mapped.suggest("にほ", maxSuggestions = 5))
        assertEquals(expected.suggest("にほ", learned = mapOf("日本語" to 3)), mapped.suggest("にほ", learned = mapOf("日本語" to 3)))
        assertEquals(expected.topCandidates(7), mapped.topCandidates(7))
        assertEquals(expected.matchesInput("日本", "にほ"), mapped.matchesInput("日本", "にほ"))
        assertEquals(expected.matchesInput("猫", "にほ"), mapped.matchesInput("猫", "にほ"))
        assertEquals(listOf("日本", "日本語"), mapped.suggest("にほ", maxSuggestions = 5))
    }

    private fun binary(records: List<JapaneseReadingRecord>): ByteBuffer {
        val magic = byteArrayOf(89, 75, 74, 80, 78, 88, 49, 0)
        val rows = records.map { it.reading.toByteArray(StandardCharsets.UTF_8) to it.word.toByteArray(StandardCharsets.UTF_8) }
        val payload = ByteBuffer.allocate(rows.sumOf { 4 + it.first.size + it.second.size }).order(ByteOrder.LITTLE_ENDIAN)
        rows.forEach { (reading, word) -> payload.putShort(reading.size.toShort()).putShort(word.size.toShort()).put(reading).put(word) }
        val postings = linkedMapOf<String, MutableList<Int>>()
        records.forEachIndexed { id, record ->
            val first = JapaneseScriptPolicy.normalizeReading(record.reading).codePointAt(0)
            val key = String(Character.toChars(first))
            postings.getOrPut(key) { mutableListOf() }.add(id)
        }
        val suffix = ByteBuffer.allocate(postings.entries.sumOf { (key, ids) -> 6 + key.toByteArray().size + ids.size * 4 }).order(ByteOrder.LITTLE_ENDIAN)
        postings.forEach { (key, ids) ->
            val bytes = key.toByteArray(StandardCharsets.UTF_8)
            suffix.putShort(bytes.size.toShort()).putInt(ids.size).put(bytes)
            ids.forEach(suffix::putInt)
        }
        return ByteBuffer.allocate(24 + payload.capacity() + suffix.capacity()).order(ByteOrder.LITTLE_ENDIAN)
            .put(magic).putInt(1).putInt(records.size).putInt(payload.capacity()).putInt(postings.size)
            .put(payload.array()).put(suffix.array()).flip() as ByteBuffer
    }
}
