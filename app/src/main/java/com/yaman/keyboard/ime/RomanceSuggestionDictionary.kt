package com.yaman.keyboard.ime

import android.content.res.AssetManager
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets

/** Reads frequency-ranked French/Spanish candidates from mapped files without building a word-prefix map. */
internal class RomanceSuggestionDictionary private constructor(
    private val language: Lang,
    private val wordCount: Int,
    private val wordsBytes: ByteBuffer,
    private val indexBytes: MappedByteBuffer,
    private val offsetsBase: Int,
    private val prefixBuckets: Map<String, IdSlice>,
    private val headsBytes: MappedByteBuffer,
    private val shortPrefixHeads: Map<String, IdSlice>,
    private val localExclusions: ArabicWordExclusionPolicy,
) {
    private data class IdSlice(val offset: Int, val count: Int)

    private val wordCache = LinkedHashMap<Int, String>(256, 0.75f, true)

    /** The prefix is already normalized by SuggestionEngine; IDs are stored in frequency order. */
    @Synchronized
    fun candidatesForPrefix(prefix: String, maxCandidates: Int): List<String> {
        val limit = maxCandidates.coerceIn(1, 256)
        val (slice, idBytes) = when {
            prefix.isEmpty() -> null to null
            prefix.length < 3 -> (shortPrefixHeads[prefix] ?: return emptyList()) to headsBytes
            else -> (prefixBuckets[prefix.take(3)] ?: return emptyList()) to indexBytes
        }
        val count = slice?.count ?: wordCount
        val result = ArrayList<String>(minOf(limit, count))
        for (position in 0 until count) {
            if (result.size >= limit) break
            val id = slice?.let { idBytes!!.getInt(it.offset + position * Int.SIZE_BYTES) } ?: position
            val word = wordAt(id)
            val identity = suggestionIdentityKey(word, language)
            if (identity.startsWith(prefix) && isLearnableSuggestionWord(word, language) &&
                !SharedSuggestionPolicy.containsBlockedWord(word) && !localExclusions.containsBlockedWord(word)
            ) {
                result += word
            }
        }
        return result
    }

    private fun wordAt(id: Int): String {
        wordCache[id]?.let { return it }
        require(id in 0 until wordCount) { "Romance dictionary ID is out of range" }
        val start = indexBytes.getLong(offsetsBase + id * Long.SIZE_BYTES).toInt()
        val end = indexBytes.getLong(offsetsBase + (id + 1) * Long.SIZE_BYTES).toInt()
        require(start >= 0 && end > start && end <= wordsBytes.limit()) { "Romance dictionary word offset is invalid" }
        require(wordsBytes.get(end - 1) == '\n'.code.toByte()) { "Romance dictionary line ending is invalid" }
        val bytes = ByteArray(end - start - 1)
        val view = wordsBytes.duplicate()
        view.position(start)
        view.get(bytes)
        val word = String(bytes, StandardCharsets.UTF_8)
        if (wordCache.size >= WORD_CACHE_LIMIT) wordCache.clear()
        wordCache[id] = word
        return word
    }

    companion object {
        private const val MAX_WORD_COUNT = RomanceLanguagePackPolicy.MAX_WORD_ENTRIES
        private const val MAX_BUCKET_COUNT = 100_000
        private const val WORD_CACHE_LIMIT = 4_096
        private val INDEX_MAGIC = byteArrayOf('Y'.code.toByte(), 'K'.code.toByte(), 'S'.code.toByte(), 'P'.code.toByte(), 'X'.code.toByte(), '1'.code.toByte(), 0)
        private val HEADS_MAGIC = byteArrayOf('Y'.code.toByte(), 'K'.code.toByte(), 'P'.code.toByte(), 'H'.code.toByte(), '1'.code.toByte(), 0)

        fun open(
            directory: File,
            language: Lang,
            expectedWordCount: Int,
            localExclusions: ArabicWordExclusionPolicy = ArabicWordExclusionPolicyProvider.current(),
        ): RomanceSuggestionDictionary {
            require(language in RomanceLanguagePackPolicy.languages) { "Unsupported Romance dictionary language" }
            val wordsFile = File(directory, RomanceLanguagePackPolicy.WORD_FILE)
            val indexFile = File(directory, RomanceLanguagePackPolicy.INDEX_FILE)
            val headsFile = File(directory, RomanceLanguagePackPolicy.PREFIX_HEADS_FILE)
            return openMapped(mapReadOnly(wordsFile), mapReadOnly(indexFile), mapReadOnly(headsFile), language, expectedWordCount, localExclusions)
        }

        /** Maps uncompressed APK assets in place; no cache copy is created. */
        fun openAssets(
            assets: AssetManager,
            assetDirectory: String,
            language: Lang,
            expectedWordCount: Int,
            localExclusions: ArabicWordExclusionPolicy = ArabicWordExclusionPolicyProvider.current(),
        ): RomanceSuggestionDictionary {
            require(language in RomanceLanguagePackPolicy.languages) { "Unsupported Romance dictionary language" }
            val words = assets.open("$assetDirectory/${RomanceLanguagePackPolicy.WORD_FILE}").use { input ->
                ByteBuffer.wrap(input.readBytes())
            }
            return openMapped(
                words,
                mapAsset(assets, "$assetDirectory/${RomanceLanguagePackPolicy.INDEX_FILE}"),
                mapAsset(assets, "$assetDirectory/${RomanceLanguagePackPolicy.PREFIX_HEADS_FILE}"),
                language, expectedWordCount, localExclusions,
            )
        }

        private fun openMapped(
            wordsBytes: ByteBuffer,
            rawIndexBytes: MappedByteBuffer,
            rawHeadsBytes: MappedByteBuffer,
            language: Lang,
            expectedWordCount: Int,
            localExclusions: ArabicWordExclusionPolicy,
        ): RomanceSuggestionDictionary {
            val indexBytes = rawIndexBytes.order(ByteOrder.LITTLE_ENDIAN) as MappedByteBuffer
            val index = parseIndex(indexBytes, expectedWordCount, wordsBytes.limit())
            val headsBytes = rawHeadsBytes.order(ByteOrder.LITTLE_ENDIAN) as MappedByteBuffer
            val heads = parseHeads(headsBytes, index.wordCount)
            return RomanceSuggestionDictionary(
                language = language,
                wordCount = index.wordCount,
                wordsBytes = wordsBytes,
                indexBytes = indexBytes,
                offsetsBase = index.offsetsBase,
                prefixBuckets = index.buckets,
                headsBytes = headsBytes,
                shortPrefixHeads = heads,
                localExclusions = localExclusions,
            )
        }

        fun validateFiles(directory: File, language: Lang, expectedWordCount: Int) {
            require(language in RomanceLanguagePackPolicy.languages) { "Unsupported Romance dictionary language" }
            val wordsBytes = mapReadOnly(File(directory, RomanceLanguagePackPolicy.WORD_FILE))
            val indexBytes = mapReadOnly(File(directory, RomanceLanguagePackPolicy.INDEX_FILE))
                .order(ByteOrder.LITTLE_ENDIAN) as MappedByteBuffer
            val index = parseIndex(indexBytes, expectedWordCount, wordsBytes.limit())
            val headsBytes = mapReadOnly(File(directory, RomanceLanguagePackPolicy.PREFIX_HEADS_FILE))
                .order(ByteOrder.LITTLE_ENDIAN) as MappedByteBuffer
            parseHeads(headsBytes, index.wordCount)
            require(wordsBytes.limit() > 0 && wordsBytes.get(wordsBytes.limit() - 1) == '\n'.code.toByte()) {
                "Romance dictionary word file is missing its final newline"
            }
            for (wordId in 0 until index.wordCount) {
                val end = indexBytes.getLong(index.offsetsBase + (wordId + 1) * Long.SIZE_BYTES).toInt()
                require(end > 0 && wordsBytes.get(end - 1) == '\n'.code.toByte()) {
                    "Romance dictionary offset does not end at a line boundary"
                }
            }
        }

        private data class ParsedIndex(val wordCount: Int, val offsetsBase: Int, val buckets: Map<String, IdSlice>)

        private fun parseIndex(bytes: MappedByteBuffer, expectedWordCount: Int, wordFileBytes: Int): ParsedIndex {
            val cursor = Cursor(bytes)
            cursor.expectMagic(INDEX_MAGIC)
            require(cursor.readInt() == 1) { "Unsupported Romance suggestion-index version" }
            val wordCount = cursor.readInt()
            val offsetsCount = cursor.readInt()
            require(wordCount in 1..MAX_WORD_COUNT && wordCount == expectedWordCount) {
                "Romance suggestion-index word count mismatch"
            }
            require(offsetsCount == wordCount + 1) { "Romance suggestion-index offset count mismatch" }
            val offsetsBase = cursor.position
            val offsetsBytes = offsetsCount.toLong() * Long.SIZE_BYTES
            require(offsetsBytes <= cursor.remaining.toLong()) { "Romance suggestion-index offsets are truncated" }
            var previous = -1L
            for (index in 0..wordCount) {
                val offset = bytes.getLong(offsetsBase + index * Long.SIZE_BYTES)
                require(offset >= 0 && offset <= wordFileBytes.toLong() && (index == 0 && offset == 0L || index > 0 && offset > previous)) {
                    "Romance suggestion-index offsets are invalid"
                }
                previous = offset
            }
            require(previous == wordFileBytes.toLong()) { "Romance suggestion-index final offset mismatch" }
            cursor.position = offsetsBase + offsetsBytes.toInt()
            val bucketCount = cursor.readInt()
            require(bucketCount in 1..MAX_BUCKET_COUNT) { "Romance suggestion-index bucket count is invalid" }
            val buckets = HashMap<String, IdSlice>(bucketCount * 2)
            repeat(bucketCount) {
                val keyLength = cursor.readUnsignedByte()
                require(keyLength in 1..12) { "Romance suggestion-index key length is invalid" }
                val key = cursor.readUtf8(keyLength)
                require(key.length == 3 && buckets[key] == null) { "Romance suggestion-index key is invalid or duplicated" }
                val count = cursor.readInt()
                require(count in 1..wordCount) { "Romance suggestion-index bucket size is invalid" }
                val idsOffset = cursor.position
                val idsBytes = count.toLong() * Int.SIZE_BYTES
                require(idsBytes <= cursor.remaining.toLong()) { "Romance suggestion-index bucket is truncated" }
                validateIds(bytes, idsOffset, count, wordCount)
                buckets[key] = IdSlice(idsOffset, count)
                cursor.position = idsOffset + idsBytes.toInt()
            }
            require(cursor.remaining == 0) { "Romance suggestion-index has trailing bytes" }
            return ParsedIndex(wordCount, offsetsBase, buckets)
        }

        private fun parseHeads(bytes: MappedByteBuffer, wordCount: Int): Map<String, IdSlice> {
            val cursor = Cursor(bytes)
            cursor.expectMagic(HEADS_MAGIC)
            val keyCount = cursor.readInt()
            require(keyCount in 1..MAX_BUCKET_COUNT) { "Romance prefix-head count is invalid" }
            val heads = HashMap<String, IdSlice>(keyCount * 2)
            repeat(keyCount) {
                val keyLength = cursor.readUnsignedByte()
                require(keyLength in 1..8) { "Romance prefix-head key length is invalid" }
                val key = cursor.readUtf8(keyLength)
                require(key.length in 1..2 && heads[key] == null) { "Romance prefix-head key is invalid or duplicated" }
                val count = cursor.readInt()
                require(count in 1..wordCount) { "Romance prefix-head size is invalid" }
                val idsOffset = cursor.position
                val idsBytes = count.toLong() * Int.SIZE_BYTES
                require(idsBytes <= cursor.remaining.toLong()) { "Romance prefix-head IDs are truncated" }
                validateIds(bytes, idsOffset, count, wordCount)
                heads[key] = IdSlice(idsOffset, count)
                cursor.position = idsOffset + idsBytes.toInt()
            }
            require(cursor.remaining == 0) { "Romance prefix-head file has trailing bytes" }
            return heads
        }

        private fun validateIds(bytes: MappedByteBuffer, offset: Int, count: Int, wordCount: Int) {
            var previous = -1
            for (index in 0 until count) {
                val id = bytes.getInt(offset + index * Int.SIZE_BYTES)
                require(id in 0 until wordCount && id > previous) { "Romance index contains an invalid or unordered ID" }
                previous = id
            }
        }

        private fun mapReadOnly(file: File): MappedByteBuffer {
            if (!file.isFile || file.length() !in 1..Int.MAX_VALUE.toLong()) throw IOException("Romance dictionary file is missing or too large")
            return RandomAccessFile(file, "r").use { input ->
                val channel = input.channel
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
        }

        private fun mapAsset(assets: AssetManager, path: String): MappedByteBuffer {
            assets.openFd(path).use { afd ->
                require(afd.length in 1..Int.MAX_VALUE.toLong()) { "Romance asset is missing or too large: $path" }
                return java.io.FileInputStream(afd.fileDescriptor).use { input ->
                    input.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.length)
                }
            }
        }

        private class Cursor(private val bytes: MappedByteBuffer) {
            var position: Int = 0
            val remaining: Int get() = bytes.limit() - position

            fun expectMagic(expected: ByteArray) {
                require(remaining >= expected.size) { "Romance index header is truncated" }
                expected.forEach { byte ->
                    require(bytes.get(position++) == byte) { "Romance index magic does not match" }
                }
            }

            fun readUnsignedByte(): Int {
                require(remaining >= 1) { "Romance index is truncated" }
                return bytes.get(position++).toInt() and 0xff
            }

            fun readInt(): Int {
                require(remaining >= Int.SIZE_BYTES) { "Romance index is truncated" }
                val value = bytes.getInt(position)
                position += Int.SIZE_BYTES
                return value
            }

            fun readUtf8(count: Int): String {
                require(count in 1..remaining) { "Romance index key is truncated" }
                val data = ByteArray(count)
                val view = bytes.duplicate()
                view.position(position)
                view.get(data)
                position += count
                return String(data, StandardCharsets.UTF_8)
            }
        }
    }
}
