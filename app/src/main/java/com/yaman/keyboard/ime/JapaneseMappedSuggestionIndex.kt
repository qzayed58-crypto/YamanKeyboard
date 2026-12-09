package com.yaman.keyboard.ime

import android.content.Context
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** mmap-backed Japanese reading index; only compact record offsets and first-letter buckets are retained. */
internal class JapaneseMappedSuggestionIndex private constructor(
    private val data: ByteBuffer,
    private val offsets: IntArray,
    private val kanaBuckets: Map<String, IntArray>,
    private val romajiBuckets: Map<String, IntArray>,
) {
    val isEmpty: Boolean get() = offsets.isEmpty()

    private fun record(id: Int): JapaneseReadingRecord {
        val b = data.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        b.position(offsets[id])
        val rLen = b.short.toInt() and 0xffff
        val wLen = b.short.toInt() and 0xffff
        val latinLen = b.short.toInt() and 0xffff
        val r = ByteArray(rLen).also(b::get)
        val w = ByteArray(wLen).also(b::get)
        val latin = ByteArray(latinLen).also(b::get)
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return JapaneseReadingRecord(
            decoder.decode(ByteBuffer.wrap(r)).toString(),
            decoder.decode(ByteBuffer.wrap(w)).toString(),
            decoder.decode(ByteBuffer.wrap(latin)).toString(),
        )
    }

    private fun isValidRecord(record: JapaneseReadingRecord): Boolean =
        isLearnableSuggestionWord(record.word, Lang.JA) &&
            JapaneseScriptPolicy.isHiraganaReading(JapaneseScriptPolicy.normalizeReading(record.reading)) &&
            JapaneseRomajiTransliterator.normalizeQuery(record.romaji.orEmpty()) != null

    fun topCandidates(maxSuggestions: Int): List<String> =
        candidates((0 until offsets.size).asSequence(), maxSuggestions)

    fun suggest(
        input: String,
        maxSuggestions: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
    ): List<String> {
        val kanaQuery = JapaneseScriptPolicy.normalizeReading(input)
            .takeIf(JapaneseScriptPolicy::isHiraganaReading)
        val romajiQuery = if (kanaQuery == null) JapaneseRomajiTransliterator.normalizeQuery(input) else null
        if (kanaQuery == null && romajiQuery == null) return emptyList()
        val ids = if (kanaQuery != null) {
            kanaBuckets[kanaQuery.substring(0, Character.charCount(kanaQuery.codePointAt(0)))]
        } else {
            romajiBuckets[romajiQuery!!.first().toString()]
        } ?: return emptyList()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.JA) }
        val seen = hashSetOf<String>()
        val matches = ids.asSequence().map { id -> id to record(id) }
            .filter { (_, rec) -> isValidRecord(rec) }
            .filter { (_, rec) ->
                if (kanaQuery != null) JapaneseScriptPolicy.normalizeReading(rec.reading).startsWith(kanaQuery)
                else rec.romaji.orEmpty().startsWith(romajiQuery!!)
            }
            .filterNot { (_, rec) -> SharedSuggestionPolicy.containsBlockedWord(rec.word) }
            .filterNot { (_, rec) -> suggestionIdentityKey(rec.word, Lang.JA) in suppressed }
            .filter { (_, rec) -> seen.add(suggestionIdentityKey(rec.word, Lang.JA)) }
            .sortedWith(
                compareByDescending<Pair<Int, JapaneseReadingRecord>> {
                    learned[suggestionIdentityKey(it.second.word, Lang.JA)] ?: 0
                }.thenBy { it.first },
            )
        return matches.take(maxSuggestions.coerceIn(1, offsets.size)).map { it.second.word }.toList()
    }

    fun matchesInput(word: String, input: String): Boolean {
        val kanaQuery = JapaneseScriptPolicy.normalizeReading(input)
            .takeIf(JapaneseScriptPolicy::isHiraganaReading)
        val romajiQuery = if (kanaQuery == null) JapaneseRomajiTransliterator.normalizeQuery(input) else null
        if (kanaQuery == null && romajiQuery == null) return false
        val ids = if (kanaQuery != null) {
            kanaBuckets[kanaQuery.substring(0, Character.charCount(kanaQuery.codePointAt(0)))]
        } else {
            romajiBuckets[romajiQuery!!.first().toString()]
        } ?: return false
        return ids.asSequence().map(::record).any { record ->
            isValidRecord(record) && record.word == word && if (kanaQuery != null) {
                JapaneseScriptPolicy.normalizeReading(record.reading).startsWith(kanaQuery)
            } else {
                record.romaji.orEmpty().startsWith(romajiQuery!!)
            }
        }
    }

    private fun candidates(ids: Sequence<Int>, max: Int): List<String> {
        val seen = hashSetOf<String>()
        return ids.map(::record).filter(::isValidRecord)
            .filterNot { SharedSuggestionPolicy.containsBlockedWord(it.word) }
            .filter { seen.add(suggestionIdentityKey(it.word, Lang.JA)) }
            .take(max.coerceIn(0, 7)).map { it.word }.toList()
    }

    companion object {
        private val MAGIC = byteArrayOf(89, 75, 74, 80, 78, 88, 49, 0)
        private const val HEADER_SIZE = 28

        fun openBundled(context: Context): JapaneseMappedSuggestionIndex {
            val fd = context.assets.openFd("language_packs/japanese/suggestions.bin")
            fd.use { descriptor ->
                if (descriptor.length > Int.MAX_VALUE) throw IOException("Japanese index is too large")
                val mapped = FileInputStream(descriptor.fileDescriptor).use {
                    it.channel.map(FileChannel.MapMode.READ_ONLY, descriptor.startOffset, descriptor.length)
                }
                return open(mapped)
            }
        }

        internal fun openForTest(source: ByteBuffer) = open(source)

        private fun open(source: ByteBuffer): JapaneseMappedSuggestionIndex {
            val b = source.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
            require(b.limit() >= HEADER_SIZE)
            val magic = ByteArray(8)
            b.duplicate().get(magic)
            require(magic.contentEquals(MAGIC))
            require(b.getInt(8) == 2)
            val count = b.getInt(12)
            val payloadSize = b.getInt(16)
            val kanaBucketCount = b.getInt(20)
            val romajiBucketCount = b.getInt(24)
            require(
                count in 1..2_000_000 && payloadSize > 0 &&
                    kanaBucketCount in 1..20_000 && romajiBucketCount in 1..26 &&
                    HEADER_SIZE.toLong() + payloadSize <= b.limit(),
            )
            val offsets = IntArray(count)
            var pos = HEADER_SIZE
            val payloadEnd = pos + payloadSize
            for (i in 0 until count) {
                offsets[i] = pos
                require(pos + 6 <= payloadEnd)
                val r = b.getShort(pos).toInt() and 0xffff
                val w = b.getShort(pos + 2).toInt() and 0xffff
                val latin = b.getShort(pos + 4).toInt() and 0xffff
                pos += 6 + r + w + latin
                require(r > 0 && w > 0 && latin > 0 && pos <= payloadEnd)
            }
            require(pos == payloadEnd)

            fun readBuckets(bucketCount: Int, romanized: Boolean): Map<String, IntArray> {
                val buckets = HashMap<String, IntArray>(bucketCount * 2)
                repeat(bucketCount) {
                    require(pos + 6 <= b.limit())
                    val keyLen = b.getShort(pos).toInt() and 0xffff
                    val n = b.getInt(pos + 2)
                    pos += 6
                    require(keyLen in 1..4 && n in 1..count && pos + keyLen + n.toLong() * 4 <= b.limit())
                    val keyBytes = ByteArray(keyLen)
                    val view = b.duplicate()
                    view.position(pos)
                    view.get(keyBytes)
                    pos += keyLen
                    val key = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(keyBytes)).toString()
                    if (romanized) require(key.length == 1 && key[0] in 'a'..'z')
                    else require(key.codePointCount(0, key.length) == 1)
                    val ids = IntArray(n)
                    repeat(n) { i ->
                        ids[i] = b.getInt(pos).also { require(it in 0 until count) }
                        pos += 4
                    }
                    require(buckets.put(key, ids) == null)
                }
                return buckets
            }

            val kanaBuckets = readBuckets(kanaBucketCount, romanized = false)
            val romajiBuckets = readBuckets(romajiBucketCount, romanized = true)
            require(pos == b.limit())
            return JapaneseMappedSuggestionIndex(b, offsets, kanaBuckets, romajiBuckets)
        }
    }
}
