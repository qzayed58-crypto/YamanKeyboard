package com.yaman.keyboard.translate

import java.io.IOException
import java.nio.charset.StandardCharsets

internal data class TranslationChunk(val text: String, val separatorAfter: String)

/** Splits MyMemory requests below the documented 500-byte q limit without losing source separators. */
internal object TranslationTextChunker {
    private const val MAX_QUERY_BYTES = 450
    private val API_BREAKS = setOf('.', '!', '?', '؟', '۔', ',', '،', ';', '؛').map { it.code }.toSet()

    fun split(value: String, maxBytes: Int = MAX_QUERY_BYTES): List<TranslationChunk> {
        require(maxBytes > 0) { "maxBytes must be positive" }
        if (value.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) return listOf(TranslationChunk(value, ""))
        val chunks = mutableListOf<TranslationChunk>()
        var remaining = value
        while (remaining.isNotEmpty()) {
            var offset = 0
            var byteCount = 0
            var safeBreak = 0
            while (offset < remaining.length) {
                val codePoint = remaining.codePointAt(offset)
                val next = offset + Character.charCount(codePoint)
                val cpBytes = String(Character.toChars(codePoint)).toByteArray(StandardCharsets.UTF_8).size
                if (byteCount + cpBytes > maxBytes) break
                byteCount += cpBytes
                offset = next
                if (Character.isWhitespace(codePoint) || codePoint in API_BREAKS) safeBreak = offset
            }
            if (offset == 0) throw IOException("unbreakable_text")
            val end = if (offset < remaining.length && safeBreak > 0) safeBreak else offset
            val rawChunk = remaining.substring(0, end)
            val separator = rawChunk.takeLastWhile { it.isWhitespace() }
            val query = rawChunk.dropLast(separator.length)
            if (query.isNotEmpty() || separator.isNotEmpty()) chunks += TranslationChunk(query, separator)
            remaining = remaining.substring(end)
        }
        return chunks.ifEmpty { listOf(TranslationChunk(value, "")) }
    }
}
