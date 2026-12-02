package com.yaman.keyboard.ime

import android.content.Context
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.LinkedHashMap

/** Compact, source-order prefix index for Turkish, Indonesian, and Korean bundled words. */
internal class MappedWordPrefixIndex private constructor(
    private val language: Lang,
    private val bytes: ByteBuffer,
    private val wordCount: Int,
    private val offsetsBase: Int,
    private val wordsBase: Int,
    private val wordBytes: Int,
    private val buckets: Map<String, BucketSlice>,
) {
    private data class BucketSlice(val offset: Int, val count: Int, val byteLength: Int)

    private val wordCache = LinkedHashMap<Int, String>(256, 0.75f, true)

    val size: Int get() = wordCount

    /** Candidates are yielded lazily in original frequency/source order. */
    fun candidatesForPrefix(prefix: String): Sequence<String> {
        val normalized = normalizeSuggestionText(prefix, language)
        if (normalized.isEmpty()) return sequence { for (id in 0 until wordCount) yield(wordAt(id)) }
        val key = normalized.take(PREFIX_KEY_LENGTH)
        val slice = buckets[key] ?: return emptySequence()
        return sequence {
            var cursor = slice.offset
            var previousId = 0
            repeat(slice.count) { position ->
                var value = 0
                var shift = 0
                while (true) {
                    check(cursor < slice.offset + slice.byteLength) { "Mapped word prefix IDs are truncated" }
                    val next = bytes.get(cursor++).toInt() and 0xff
                    check(shift <= 28) { "Mapped word prefix ID varint is too wide" }
                    value = value or ((next and 0x7f) shl shift)
                    if (next and 0x80 == 0) break
                    shift += 7
                }
                val id = if (position == 0) value else previousId + value
                previousId = id
                val word = wordAt(id)
                if (suggestionIdentityKey(word, language).startsWith(normalized)) yield(word)
            }
            check(cursor == slice.offset + slice.byteLength) { "Mapped word prefix bucket has trailing bytes" }
        }
    }

    @Synchronized
    private fun wordAt(id: Int): String {
        wordCache[id]?.let { return it }
        require(id in 0 until wordCount) { "Mapped word ID is out of range" }
        val start = bytes.getInt(offsetsBase + id * Int.SIZE_BYTES)
        val end = bytes.getInt(offsetsBase + (id + 1) * Int.SIZE_BYTES)
        require(start >= 0 && end > start && end <= wordBytes) { "Mapped word offset is invalid" }
        require(bytes.get(wordsBase + end - 1) == '\n'.code.toByte()) { "Mapped word line ending is invalid" }
        val data = ByteArray(end - start - 1)
        val view = bytes.duplicate()
        view.position(wordsBase + start)
        view.get(data)
        val word = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(data)).toString()
        if (wordCache.size >= WORD_CACHE_LIMIT) wordCache.clear()
        wordCache[id] = word
        return word
    }

    companion object {
        private const val PREFIX_KEY_LENGTH = 3
        private const val WORD_CACHE_LIMIT = 4_096
        private const val HEADER_SIZE = 28
        private const val MAX_WORD_COUNT = 2_000_000
        private const val MAX_BUCKET_COUNT = 200_000
        private val MAGIC = byteArrayOf('Y'.code.toByte(), 'K'.code.toByte(), 'W'.code.toByte(), 'P'.code.toByte(), 'X'.code.toByte(), '1'.code.toByte(), 0, 0)

        fun openBundled(context: Context, language: Lang): MappedWordPrefixIndex {
            val asset = when (language) {
                Lang.TR -> "language_packs/turkish/suggestions.bin"
                Lang.ID -> "language_packs/indonesian/suggestions.bin"
                Lang.KO -> "language_packs/korean/suggestions.bin"
                else -> throw IllegalArgumentException("No mapped word index for ${language.id}")
            }
            val descriptor = context.assets.openFd(asset)
            descriptor.use { fd ->
                if (fd.length !in HEADER_SIZE.toLong()..Int.MAX_VALUE.toLong()) {
                    throw IOException("Bundled word index is missing or too large: $asset")
                }
                val mapped = FileInputStream(fd.fileDescriptor).use { input ->
                    input.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                }
                return open(mapped, language)
            }
        }

        internal fun openForTest(buffer: ByteBuffer, language: Lang): MappedWordPrefixIndex = open(buffer, language)

        private fun open(source: ByteBuffer, language: Lang): MappedWordPrefixIndex {
            val bytes = source.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.limit() in HEADER_SIZE..Int.MAX_VALUE) { "Mapped word index size is invalid" }
            val cursor = Cursor(bytes)
            cursor.expectMagic(MAGIC)
            require(cursor.readInt() == 1) { "Unsupported mapped word-index version" }
            val wordCount = cursor.readInt()
            val wordBytes = cursor.readInt()
            val offsetsCount = cursor.readInt()
            val bucketCount = cursor.readInt()
            require(wordCount in 1..MAX_WORD_COUNT && offsetsCount == wordCount + 1) {
                "Mapped word-index word count is invalid"
            }
            require(wordBytes > wordCount && bucketCount in 1..MAX_BUCKET_COUNT) {
                "Mapped word-index payload dimensions are invalid"
            }
            val offsetsBase = cursor.position
            val offsetsBytes = offsetsCount.toLong() * Int.SIZE_BYTES
            require(offsetsBytes <= cursor.remaining.toLong()) { "Mapped word-index offsets are truncated" }
            var previous = -1
            for (index in 0..wordCount) {
                val offset = bytes.getInt(offsetsBase + index * Int.SIZE_BYTES)
                require(offset in 0..wordBytes && (index == 0 && offset == 0 || index > 0 && offset > previous)) {
                    "Mapped word-index offsets are invalid"
                }
                previous = offset
            }
            require(previous == wordBytes) { "Mapped word-index final offset does not match its word payload" }
            cursor.position = offsetsBase + offsetsBytes.toInt()
            val wordsBase = cursor.position
            require(wordBytes.toLong() <= cursor.remaining.toLong()) { "Mapped word-index text is truncated" }
            var lastEnd = 0
            for (id in 0 until wordCount) {
                val start = bytes.getInt(offsetsBase + id * Int.SIZE_BYTES)
                val end = bytes.getInt(offsetsBase + (id + 1) * Int.SIZE_BYTES)
                require(start == lastEnd && end > start && bytes.get(wordsBase + end - 1) == '\n'.code.toByte()) {
                    "Mapped word-index word boundary is invalid"
                }
                for (position in start until end - 1) {
                    require(bytes.get(wordsBase + position) != '\n'.code.toByte() && bytes.get(wordsBase + position) != '\r'.code.toByte()) {
                        "Mapped word-index word contains a line break"
                    }
                }
                lastEnd = end
            }
            cursor.position = wordsBase + wordBytes
            val buckets = HashMap<String, BucketSlice>(bucketCount * 2)
            var previousKey: String? = null
            repeat(bucketCount) {
                val keyLength = cursor.readUnsignedByte()
                require(keyLength in 1..12) { "Mapped word-index bucket key length is invalid" }
                val key = cursor.readUtf8(keyLength)
                require(key.codePointCount(0, key.length) in 1..PREFIX_KEY_LENGTH &&
                    previousKey?.let { it < key } != false
                ) { "Mapped word-index bucket keys are invalid or unordered" }
                previousKey = key
                val count = cursor.readInt()
                val byteLength = cursor.readInt()
                require(count in 1..wordCount && byteLength in 1..cursor.remaining) {
                    "Mapped word-index bucket dimensions are invalid"
                }
                val sliceOffset = cursor.position
                val end = sliceOffset + byteLength
                var varintCursor = sliceOffset
                var previousId = -1
                repeat(count) { position ->
                    var value = 0L
                    var shift = 0
                    while (true) {
                        require(varintCursor < end && shift <= 28) { "Mapped word-index ID list is malformed" }
                        val next = bytes.get(varintCursor++).toInt() and 0xff
                        value = value or ((next and 0x7f).toLong() shl shift)
                        if (next and 0x80 == 0) break
                        shift += 7
                    }
                    val id = if (position == 0) value else previousId.toLong() + value
                    require(id in 0 until wordCount.toLong() && id > previousId) {
                        "Mapped word-index contains an invalid or unordered ID"
                    }
                    previousId = id.toInt()
                }
                require(varintCursor == end) { "Mapped word-index ID list has trailing bytes" }
                buckets[key] = BucketSlice(sliceOffset, count, byteLength)
                cursor.position = end
            }
            require(cursor.remaining == 0) { "Mapped word-index contains trailing bytes" }
            return MappedWordPrefixIndex(language, bytes, wordCount, offsetsBase, wordsBase, wordBytes, buckets)
        }

        private class Cursor(private val bytes: ByteBuffer) {
            var position: Int = 0
            val remaining: Int get() = bytes.limit() - position

            fun expectMagic(expected: ByteArray) {
                require(remaining >= expected.size) { "Mapped word-index header is truncated" }
                expected.forEach { require(bytes.get(position++) == it) { "Mapped word-index magic mismatch" } }
            }

            fun readUnsignedByte(): Int {
                require(remaining >= 1) { "Mapped word-index file is truncated" }
                return bytes.get(position++).toInt() and 0xff
            }

            fun readInt(): Int {
                require(remaining >= Int.SIZE_BYTES) { "Mapped word-index file is truncated" }
                val value = bytes.getInt(position)
                position += Int.SIZE_BYTES
                return value
            }

            fun readUtf8(length: Int): String {
                require(length in 1..remaining) { "Mapped word-index key is truncated" }
                val data = ByteArray(length)
                val view = bytes.duplicate()
                view.position(position)
                view.get(data)
                position += length
                return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString()
            }
        }
    }
}
