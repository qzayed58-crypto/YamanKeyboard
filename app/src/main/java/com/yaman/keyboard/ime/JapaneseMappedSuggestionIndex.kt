package com.yaman.keyboard.ime

import android.content.Context
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** mmap-backed Japanese reading index; only compact record offsets and first-kana buckets are retained. */
internal class JapaneseMappedSuggestionIndex private constructor(
    private val data: ByteBuffer,
    private val offsets: IntArray,
    private val buckets: Map<String, IntArray>,
) {
    val isEmpty: Boolean get() = offsets.isEmpty()
    private fun record(id: Int): JapaneseReadingRecord {
        val b = data.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        b.position(offsets[id])
        val rLen = b.short.toInt() and 0xffff
        val wLen = b.short.toInt() and 0xffff
        val r = ByteArray(rLen).also(b::get)
        val w = ByteArray(wLen).also(b::get)
        val decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return JapaneseReadingRecord(decoder.decode(ByteBuffer.wrap(r)).toString(), decoder.decode(ByteBuffer.wrap(w)).toString())
    }

    private fun isValidRecord(record: JapaneseReadingRecord): Boolean =
        isLearnableSuggestionWord(record.word, Lang.JA) &&
            JapaneseScriptPolicy.isHiraganaReading(JapaneseScriptPolicy.normalizeReading(record.reading))

    fun topCandidates(maxSuggestions: Int): List<String> = candidates((0 until offsets.size).asSequence(), maxSuggestions)

    fun suggest(input: String, maxSuggestions: Int = 7, learned: Map<String, Int> = emptyMap(), suppressedCandidates: Set<String> = emptySet()): List<String> {
        val q = JapaneseScriptPolicy.normalizeReading(input)
        if (!JapaneseScriptPolicy.isHiraganaReading(q)) return emptyList()
        val ids = buckets[q.substring(0, Character.charCount(q.codePointAt(0)))] ?: return emptyList()
        val seen = hashSetOf<String>()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.JA) }
        val matches = ids.asSequence().map { id -> id to record(id) }
            .filter { (_, rec) -> isValidRecord(rec) }
            .filter { (id, rec) -> JapaneseScriptPolicy.normalizeReading(rec.reading).startsWith(q) }
            .filterNot { (_, rec) -> SharedSuggestionPolicy.containsBlockedWord(rec.word) }
            .filterNot { (_, rec) -> suggestionIdentityKey(rec.word, Lang.JA) in suppressed }
            .filter { (_, rec) -> seen.add(suggestionIdentityKey(rec.word, Lang.JA)) }
            .sortedWith(compareByDescending<Pair<Int, JapaneseReadingRecord>> { learned[suggestionIdentityKey(it.second.word, Lang.JA)] ?: 0 }.thenBy { it.first })
        return matches.take(maxSuggestions.coerceIn(1, 7)).map { it.second.word }.toList()
    }

    fun matchesInput(word: String, input: String): Boolean {
        val q = JapaneseScriptPolicy.normalizeReading(input)
        if (!JapaneseScriptPolicy.isHiraganaReading(q)) return false
        return buckets[q.substring(0, Character.charCount(q.codePointAt(0)))]?.asSequence()?.map(::record)
            ?.any { isValidRecord(it) && it.word == word && JapaneseScriptPolicy.normalizeReading(it.reading).startsWith(q) }
            ?: false
    }

    private fun candidates(ids: Sequence<Int>, max: Int): List<String> {
        val seen = hashSetOf<String>()
        return ids.map(::record).filter(::isValidRecord)
            .filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) }
            .filter { seen.add(suggestionIdentityKey(it.word, Lang.JA)) }.take(max.coerceIn(0, 7)).map { it.word }.toList()
    }

    companion object {
        private val MAGIC = byteArrayOf(89, 75, 74, 80, 78, 88, 49, 0)
        fun openBundled(context: Context): JapaneseMappedSuggestionIndex {
            val fd = context.assets.openFd("language_packs/japanese/suggestions.bin")
            fd.use { descriptor ->
                if (descriptor.length > Int.MAX_VALUE) throw IOException("Japanese index is too large")
                val mapped = FileInputStream(descriptor.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, descriptor.startOffset, descriptor.length) }
                return open(mapped)
            }
        }
        internal fun openForTest(source: ByteBuffer) = open(source)
        private fun open(source: ByteBuffer): JapaneseMappedSuggestionIndex {
            val b = source.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
            require(b.limit() >= 24)
            val magic = ByteArray(8)
            b.duplicate().get(magic)
            require(magic.contentEquals(MAGIC))
            require(b.getInt(8) == 1)
            val count = b.getInt(12); val payloadSize = b.getInt(16); val bucketCount = b.getInt(20)
            require(count in 1..2_000_000 && payloadSize > 0 && bucketCount in 1..20_000 && 24L + payloadSize <= b.limit())
            val offsets = IntArray(count)
            var pos = 24; val payloadEnd = pos + payloadSize
            for (i in 0 until count) {
                offsets[i] = pos
                require(pos + 4 <= payloadEnd)
                val r = b.getShort(pos).toInt() and 0xffff; val w = b.getShort(pos + 2).toInt() and 0xffff
                pos += 4 + r + w
                require(r > 0 && w > 0 && pos <= payloadEnd)
            }
            require(pos == payloadEnd)
            val buckets = HashMap<String, IntArray>(bucketCount * 2)
            pos = payloadEnd
            repeat(bucketCount) {
                require(pos + 6 <= b.limit())
                val keyLen = b.getShort(pos).toInt() and 0xffff; val n = b.getInt(pos + 2); pos += 6
                require(keyLen in 1..4 && n in 1..count && pos + keyLen + n.toLong() * 4 <= b.limit())
                val keyBytes = ByteArray(keyLen); val view = b.duplicate(); view.position(pos); view.get(keyBytes); pos += keyLen
                val key = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(keyBytes)).toString()
                require(key.codePointCount(0, key.length) == 1)
                val ids = IntArray(n)
                repeat(n) { i -> ids[i] = b.getInt(pos).also { require(it in 0 until count) }; pos += 4 }
                require(buckets.put(key, ids) == null)
            }
            require(pos == b.limit())
            return JapaneseMappedSuggestionIndex(b, offsets, buckets)
        }
    }
}
