package com.yaman.keyboard.ime

import android.content.Context
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** Random-access reader for the precomputed YCPX v2 mmap asset. */
internal class ChinesePinyinBinaryReader private constructor(
    private val buffer: ByteBuffer,
    val size: Int,
    private val offsetsPosition: Int,
    private val recordsStart: Int,
    private val recordsEnd: Int,
    private val letterPostings: Array<PostingSlice>,
    private val bigramPostings: Array<PostingSlice>,
    private val firstCharacterPostings: Map<String, PostingSlice>,
    private val followingPostings: Map<FollowingKey, PostingSlice>,
) : Closeable {
    internal data class PostingSlice(val idsOffset: Int, val count: Int)
    data class Record(val word: String, val pinyin: String)
    data class FollowingKey(val character: String, val syllable: String, val tone: Int)

    private var readCount = 0

    @Synchronized
    fun next(): Record? = if (readCount >= size) null else recordAt(readCount++)

    @Synchronized
    fun rewind() {
        readCount = 0
    }

    override fun close() = Unit

    fun recordAt(index: Int): Record {
        if (index !in 0 until size) throw IndexOutOfBoundsException("Chinese record index is out of range")
        val offset = buffer.getInt(offsetsPosition + index * Int.SIZE_BYTES)
        val end = buffer.getInt(offsetsPosition + (index + 1) * Int.SIZE_BYTES)
        if (offset < recordsStart || end > recordsEnd || end < offset || end - offset < RECORD_HEADER_BYTES) {
            throw IOException("Invalid Chinese binary index")
        }
        val wordLength = buffer.getShort(offset).toInt() and 0xffff
        val readingLength = buffer.getShort(offset + 2).toInt() and 0xffff
        if (offset.toLong() + RECORD_HEADER_BYTES + wordLength + readingLength != end.toLong()) {
            throw IOException("Invalid Chinese binary index")
        }
        return Record(
            decode(offset + RECORD_HEADER_BYTES, wordLength),
            decode(offset + RECORD_HEADER_BYTES + wordLength, readingLength),
        )
    }

    fun letterIds(index: Int): Sequence<Int> = postingIds(letterPostings[index])

    fun bigramIds(index: Int): Sequence<Int> = postingIds(bigramPostings[index])

    fun firstCharacterIds(character: String): Sequence<Int> =
        firstCharacterPostings[character]?.let(::postingIds) ?: emptySequence()

    fun followingIds(key: FollowingKey): Sequence<Int> =
        followingPostings[key]?.let(::postingIds) ?: emptySequence()

    private fun postingIds(slice: PostingSlice): Sequence<Int> = sequence {
        repeat(slice.count) { position ->
            val id = buffer.getInt(slice.idsOffset + position * Int.SIZE_BYTES)
            if (id !in 0 until size) throw IOException("Invalid Chinese posting ID")
            yield(id)
        }
    }

    private fun decode(offset: Int, length: Int): String {
        val view = buffer.asReadOnlyBuffer()
        view.position(offset)
        view.limit(offset + length)
        return Charsets.UTF_8.newDecoder().decode(view.slice()).toString()
    }

    companion object {
        private const val HEADER_BYTES = 32
        private const val RECORD_HEADER_BYTES = 4
        private const val LETTER_BUCKET_COUNT = 26
        private const val BIGRAM_BUCKET_COUNT = 26 * 26
        private const val MAGIC = 0x59435058
        private const val VERSION = 2

        fun openBundled(context: Context): ChinesePinyinBinaryReader {
            val prefix = "${ChineseLanguagePackPolicy.ASSET_DIRECTORY}/"
            val descriptor = context.assets.openFd(prefix + "chinese_pinyin.bin")
            try {
                val mapped = FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                    channel.map(FileChannel.MapMode.READ_ONLY, descriptor.startOffset, descriptor.length)
                        .order(ByteOrder.BIG_ENDIAN)
                }
                val reader = fromBuffer(mapped)
                val manifestBytes = context.assets.open(prefix + ChineseLanguagePackPolicy.MANIFEST_FILE)
                    .use { it.readBytes() }
                val manifest = LanguagePackManifestPolicy.parse(
                    manifestBytes,
                    ChineseLanguagePackPolicy.LANGUAGE_NAME,
                    listOf(
                        setOf(
                            ChineseLanguagePackPolicy.WORDS_FILE,
                            ChineseLanguagePackPolicy.PINYIN_FILE,
                            "chinese_pinyin.bin",
                        ),
                    ),
                )
                val spec = manifest.files.getValue("chinese_pinyin.bin")
                if (reader.size != spec.entries ||
                    (spec.bytes != null && spec.bytes != mapped.limit().toLong()) ||
                    spec.sha256 != sha256(mapped)
                ) {
                    throw IOException("Chinese binary index does not match its manifest")
                }
                return reader
            } finally {
                descriptor.close()
            }
        }

        private fun sha256(buffer: ByteBuffer): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(buffer.asReadOnlyBuffer())
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        internal fun fromBuffer(bytes: ByteBuffer): ChinesePinyinBinaryReader {
            val buffer = bytes.asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN)
            val limit = buffer.limit()
            if (limit < HEADER_BYTES || buffer.getInt(0) != MAGIC || buffer.getInt(4) != VERSION) {
                throw IOException("Unsupported Chinese binary index")
            }

            val count = buffer.getInt(8)
            val offsets = buffer.getInt(12)
            val metadata = buffer.getInt(16)
            val records = buffer.getInt(20)
            val metadataLength = buffer.getInt(24)
            val recordsLength = buffer.getInt(28)
            val expectedMetadata = HEADER_BYTES.toLong() + (count.toLong() + 1L) * Int.SIZE_BYTES
            if (count < 0 || offsets != HEADER_BYTES || metadata.toLong() != expectedMetadata ||
                metadataLength < 0 || records.toLong() != metadata.toLong() + metadataLength ||
                recordsLength < 0 || records.toLong() + recordsLength != limit.toLong()
            ) {
                throw IOException("Invalid Chinese binary index")
            }

            val cursor = Cursor(buffer, metadata, records)
            val letters = Array(LETTER_BUCKET_COUNT) { cursor.posting(count) }
            val bigrams = Array(BIGRAM_BUCKET_COUNT) { cursor.posting(count) }
            val firstCount = cursor.count(count)
            val first = HashMap<String, PostingSlice>(firstCount)
            repeat(firstCount) {
                first[cursor.string()] = cursor.posting(count)
            }
            val followingCount = cursor.count(count)
            val following = HashMap<FollowingKey, PostingSlice>(followingCount)
            repeat(followingCount) {
                val character = cursor.string()
                val syllable = cursor.string()
                val tone = cursor.byte()
                following[FollowingKey(character, syllable, tone)] = cursor.posting(count)
            }
            if (cursor.position != records) throw IOException("Invalid Chinese binary metadata")

            val recordsEndLong = records.toLong() + recordsLength
            val firstOffset = buffer.getInt(offsets)
            val finalOffset = buffer.getInt(offsets + count * Int.SIZE_BYTES)
            if (recordsEndLong > Int.MAX_VALUE || firstOffset != records ||
                finalOffset.toLong() != recordsEndLong
            ) {
                throw IOException("Invalid Chinese binary offset table")
            }

            return ChinesePinyinBinaryReader(
                buffer = buffer,
                size = count,
                offsetsPosition = offsets,
                recordsStart = records,
                recordsEnd = recordsEndLong.toInt(),
                letterPostings = letters,
                bigramPostings = bigrams,
                firstCharacterPostings = first,
                followingPostings = following,
            )
        }

        private class Cursor(
            private val buffer: ByteBuffer,
            var position: Int,
            private val limit: Int,
        ) {
            fun count(maximumRecords: Int): Int {
                if (position.toLong() + Int.SIZE_BYTES > limit.toLong()) {
                    throw IOException("Invalid Chinese binary metadata")
                }
                val count = buffer.getInt(position)
                position += Int.SIZE_BYTES
                if (count < 0 || count.toLong() > maximumRecords.toLong() * 100L) {
                    throw IOException("Invalid Chinese posting count")
                }
                return count
            }

            fun posting(maximumRecords: Int): PostingSlice {
                val count = count(maximumRecords)
                val bytes = count.toLong() * Int.SIZE_BYTES
                if (bytes > limit.toLong() - position) throw IOException("Invalid Chinese posting list")
                val slice = PostingSlice(position, count)
                position += bytes.toInt()
                return slice
            }

            fun byte(): Int {
                if (position >= limit) throw IOException("Invalid Chinese binary metadata")
                return buffer.get(position++).toInt() and 0xff
            }

            fun string(): String {
                if (position.toLong() + Short.SIZE_BYTES > limit.toLong()) {
                    throw IOException("Invalid Chinese binary metadata")
                }
                val length = buffer.getShort(position).toInt() and 0xffff
                position += Short.SIZE_BYTES
                if (length > limit - position) throw IOException("Invalid Chinese binary metadata")
                val view = buffer.asReadOnlyBuffer()
                view.position(position)
                view.limit(position + length)
                position += length
                return Charsets.UTF_8.newDecoder().decode(view.slice()).toString()
            }
        }
    }
}
