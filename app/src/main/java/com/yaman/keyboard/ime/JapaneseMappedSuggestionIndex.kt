package com.yaman.keyboard.ime

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** mmap-backed reading index with sparse prefix buckets and a sorted word-hash-to-record-ID lookup. */
internal class JapaneseMappedSuggestionIndex private constructor(
    private val data: ByteBuffer,
    private val offsets: IntArray,
    private val kanaBuckets: Map<String, IntArray>,
    private val romajiBuckets: Map<String, IntArray>,
    private val wordHashIds: LongArray,
) {
    val isEmpty: Boolean get() = offsets.isEmpty()

    private fun record(id: Int): JapaneseReadingRecord = recordAtOffset(offsets[id])

    private fun recordAtOffset(offset: Int): JapaneseReadingRecord {
        val b = data.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        b.position(offset)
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
            JapaneseScriptPolicy.containsKanji(record.word) &&
            JapaneseScriptPolicy.isHiraganaReading(JapaneseScriptPolicy.normalizeReading(record.reading)) &&
            JapaneseRomajiTransliterator.normalizeQuery(record.romaji.orEmpty()) != null

    private fun postingKey(query: String, kana: Boolean): String {
        if (!kana) return query.take(4)
        val codePoints = query.codePointCount(0, query.length)
        val prefixLength = minOf(codePoints, 3)
        return if (codePoints <= prefixLength) query else query.substring(0, query.offsetByCodePoints(0, prefixLength))
    }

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
            kanaBuckets[postingKey(kanaQuery, kana = true)]
        } else {
            romajiBuckets[postingKey(romajiQuery!!, kana = false)]
        } ?: return emptyList()
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.JA) }
        val seen = hashSetOf<String>()
        val limit = maxSuggestions.coerceIn(1, offsets.size)
        val prioritized = learned.entries.mapNotNull { (word, rank) ->
            if (rank <= 0) return@mapNotNull null
            val id = findMatchingRecordId(word, kanaQuery, romajiQuery) ?: return@mapNotNull null
            val rec = record(id)
            if (SharedSuggestionPolicy.containsBlockedWord(rec.word) ||
                suggestionIdentityKey(rec.word, Lang.JA) in suppressed
            ) null else Triple(id, rec, rank)
        }.sortedWith(compareByDescending<Triple<Int, JapaneseReadingRecord, Int>> { it.third }.thenBy { it.first })
        val results = ArrayList<String>(limit)
        prioritized.forEach { (_, rec, _) ->
            if (seen.add(suggestionIdentityKey(rec.word, Lang.JA))) results += rec.word
            if (results.size >= limit) return results
        }
        val remaining = limit - results.size
        if (remaining <= 0) return results
        val dictionary = ids.asSequence().map(::record)
            .filter(::isValidRecord)
            .filter { rec ->
                if (kanaQuery != null) JapaneseScriptPolicy.normalizeReading(rec.reading).startsWith(kanaQuery)
                else rec.romaji.orEmpty().startsWith(romajiQuery!!)
            }
            .filterNot { rec -> SharedSuggestionPolicy.containsBlockedWord(rec.word) }
            .filterNot { rec -> suggestionIdentityKey(rec.word, Lang.JA) in suppressed }
            .filter { rec -> seen.add(suggestionIdentityKey(rec.word, Lang.JA)) }
            .take(remaining)
            .map { it.word }
            .toList()
        return results + dictionary
    }

    fun matchesInput(word: String, input: String): Boolean {
        if (word.isEmpty() || input.isEmpty()) return false
        val kanaQuery = JapaneseScriptPolicy.normalizeReading(input)
            .takeIf(JapaneseScriptPolicy::isHiraganaReading)
        val romajiQuery = if (kanaQuery == null) JapaneseRomajiTransliterator.normalizeQuery(input) else null
        if (kanaQuery == null && romajiQuery == null) return false
        return findMatchingRecordId(word, kanaQuery, romajiQuery) != null
    }

    private fun findMatchingRecordId(word: String, kanaQuery: String?, romajiQuery: String?): Int? {
        if (word.isEmpty() || (kanaQuery == null && romajiQuery == null)) return null
        val hash = hashUtf8(word.toByteArray(StandardCharsets.UTF_8))
        var low = 0
        var high = wordHashIds.size
        while (low < high) {
            val mid = (low + high) ushr 1
            val candidateHash = (wordHashIds[mid] shr 32).toInt()
            if (candidateHash < hash) low = mid + 1 else high = mid
        }
        while (low < wordHashIds.size) {
            val packed = wordHashIds[low++]
            if ((packed shr 32).toInt() != hash) break
            val id = packed.toInt()
            val record = record(id)
            if (record.word == word && isValidRecord(record) && if (kanaQuery != null) {
                    JapaneseScriptPolicy.normalizeReading(record.reading).startsWith(kanaQuery)
                } else record.romaji.orEmpty().startsWith(romajiQuery!!)
            ) return id
        }
        return null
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
        // AAPT inflates .gz assets and strips that suffix in the packaged APK.
        private const val INDEX_ASSET = "language_packs/japanese/suggestions.bin"

        private fun hashUtf8(bytes: ByteArray): Int {
            var hash = 0x811c9dc5.toInt()
            bytes.forEach { hash = (hash xor (it.toInt() and 0xff)) * 0x01000193 }
            return hash
        }

        private fun hashUtf8(buffer: ByteBuffer, offset: Int, length: Int): Int {
            var hash = 0x811c9dc5.toInt()
            for (i in offset until offset + length) hash = (hash xor (buffer.get(i).toInt() and 0xff)) * 0x01000193
            return hash
        }

        private fun buildWordHashIds(buffer: ByteBuffer, offsets: IntArray): LongArray {
            val index = LongArray(offsets.size) { id ->
                val offset = offsets[id]
                val readingLength = buffer.getShort(offset).toInt() and 0xffff
                val wordLength = buffer.getShort(offset + 2).toInt() and 0xffff
                val wordOffset = offset + 6 + readingLength
                val hash = hashUtf8(buffer, wordOffset, wordLength)
                (hash.toLong() shl 32) or (id.toLong() and 0xffffffffL)
            }
            java.util.Arrays.sort(index)
            return index
        }

        fun openBundled(context: Context): JapaneseMappedSuggestionIndex {
            val expectedBytes = JapaneseLanguagePackPolicy.INDEX_UNCOMPRESSED_BYTES
            val expectedSha = JapaneseLanguagePackPolicy.INDEX_UNCOMPRESSED_SHA256
            if (expectedBytes <= 0 || expectedSha.length != 64) throw IOException("Japanese index policy is incomplete")
            val cacheFile = File(context.cacheDir, "japanese_suggestions_$expectedSha.bin")
            if (!cacheFile.isFile || cacheFile.length() != expectedBytes) materializeBundledIndex(context, cacheFile, expectedBytes, expectedSha)
            return try {
                open(mapFile(cacheFile))
            } catch (firstFailure: Exception) {
                cacheFile.delete()
                materializeBundledIndex(context, cacheFile, expectedBytes, expectedSha)
                try {
                    open(mapFile(cacheFile))
                } catch (secondFailure: Exception) {
                    secondFailure.addSuppressed(firstFailure)
                    throw secondFailure
                }
            }
        }

        internal fun openForTest(source: ByteBuffer) = open(source)
        internal fun openForTest(file: File) = open(mapFile(file))

        private fun mapFile(file: File): ByteBuffer {
            val length = file.length()
            if (!file.isFile || length <= 0 || length > Int.MAX_VALUE) throw IOException("Invalid Japanese mmap file")
            return FileInputStream(file).use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0L, length) }
        }

        private fun materializeBundledIndex(context: Context, target: File, expectedBytes: Long, expectedSha: String) {
            val temporary = File.createTempFile("japanese-suggestions-", ".tmp", context.cacheDir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                context.assets.open(INDEX_ASSET).buffered().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > expectedBytes) throw IOException("Japanese index exceeds its declared size")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (total != expectedBytes || actualSha != expectedSha) throw IOException("Japanese index integrity check failed")
                if (target.exists() && !target.delete()) throw IOException("Could not replace cached Japanese index")
                if (!temporary.renameTo(target)) throw IOException("Could not install cached Japanese index")
            } finally {
                temporary.delete()
            }
        }

        private fun open(source: ByteBuffer): JapaneseMappedSuggestionIndex {
            val b = source.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
            require(b.limit() >= HEADER_SIZE)
            val magic = ByteArray(8)
            b.duplicate().get(magic)
            require(magic.contentEquals(MAGIC))
            require(b.getInt(8) == 4)
            val count = b.getInt(12)
            val payloadSize = b.getInt(16)
            val kanaBucketCount = b.getInt(20)
            val romajiBucketCount = b.getInt(24)
            require(
                count in 1..2_000_000 && payloadSize > 0 &&
                    kanaBucketCount in 1..100_000 && romajiBucketCount in 1..100_000 &&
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
                    require(keyLen in 1..9 && n in 1..count && pos.toLong() + keyLen <= b.limit())
                    val keyBytes = ByteArray(keyLen)
                    val view = b.duplicate()
                    view.position(pos)
                    view.get(keyBytes)
                    pos += keyLen
                    val key = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(keyBytes)).toString()
                    if (romanized) require(key.length in 1..4 && key.all { it in 'a'..'z' || it == '\'' })
                    else require(key.codePointCount(0, key.length) in 1..3)
                    val ids = IntArray(n)
                    var previousId = 0
                    repeat(n) { i ->
                        var delta = 0L
                        var shift = 0
                        var complete = false
                        while (!complete) {
                            require(pos < b.limit() && shift <= 28)
                            val byte = b.get(pos++).toInt() and 0xff
                            delta = delta or ((byte and 0x7f).toLong() shl shift)
                            complete = (byte and 0x80) == 0
                            if (!complete) shift += 7
                        }
                        val nextId = previousId.toLong() + delta
                        require(nextId in 0 until count.toLong() && (i == 0 || nextId > previousId))
                        ids[i] = nextId.toInt()
                        previousId = ids[i]
                    }
                    require(buckets.put(key, ids) == null)
                }
                return buckets
            }

            val kanaBuckets = readBuckets(kanaBucketCount, romanized = false)
            val romajiBuckets = readBuckets(romajiBucketCount, romanized = true)
            require(pos == b.limit())
            val wordHashIds = buildWordHashIds(b, offsets)
            return JapaneseMappedSuggestionIndex(b, offsets, kanaBuckets, romajiBuckets, wordHashIds)
        }
    }
}
