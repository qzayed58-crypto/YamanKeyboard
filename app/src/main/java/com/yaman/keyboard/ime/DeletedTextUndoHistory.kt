package com.yaman.keyboard.ime

import java.util.ArrayDeque

/** In-memory only: deleted text is never persisted or included in sync data. */
internal class DeletedTextUndoHistory(
    private val retentionMs: Long = KeyLongPressSettings.UNDO_HISTORY_RETENTION_MS,
    private val maxCodePoints: Int = MAX_CODE_POINTS,
) {
    private data class DeletedChunk(
        val codePoints: List<String>,
        val deletedAtMs: Long,
        var nextCodePoint: Int = 0,
    )

    private val chunks = ArrayDeque<DeletedChunk>()
    private var pendingCodePoints = 0

    fun recordDeletedText(text: String, nowMs: Long) {
        pruneExpired(nowMs)
        if (text.isEmpty() || maxCodePoints <= 0) return
        val codePoints = codePoints(text).take(maxCodePoints)
        if (codePoints.isEmpty()) return
        chunks.addLast(DeletedChunk(codePoints, nowMs))
        pendingCodePoints += codePoints.size
        while (pendingCodePoints > maxCodePoints && chunks.isNotEmpty()) {
            pendingCodePoints -= chunks.removeFirst().remainingCodePoints
        }
    }

    fun peekNext(nowMs: Long): String? {
        pruneExpired(nowMs)
        val chunk = chunks.peekLast() ?: return null
        return chunk.codePoints.getOrNull(chunk.nextCodePoint)
    }

    fun consumeNext(nowMs: Long): String? {
        pruneExpired(nowMs)
        val chunk = chunks.peekLast() ?: return null
        val next = chunk.codePoints.getOrNull(chunk.nextCodePoint) ?: return null
        chunk.nextCodePoint += 1
        pendingCodePoints -= 1
        if (chunk.nextCodePoint >= chunk.codePoints.size) chunks.removeLast()
        return next
    }

    fun clear() {
        chunks.clear()
        pendingCodePoints = 0
    }

    internal fun pendingCodePointCount(nowMs: Long): Int {
        pruneExpired(nowMs)
        return pendingCodePoints
    }

    private fun pruneExpired(nowMs: Long) {
        val iterator = chunks.iterator()
        while (iterator.hasNext()) {
            val chunk = iterator.next()
            if (nowMs - chunk.deletedAtMs > retentionMs) {
                pendingCodePoints -= chunk.remainingCodePoints
                iterator.remove()
            }
        }
    }

    private val DeletedChunk.remainingCodePoints: Int
        get() = (codePoints.size - nextCodePoint).coerceAtLeast(0)

    private fun codePoints(text: String): List<String> {
        val result = mutableListOf<String>()
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            result += String(Character.toChars(codePoint))
            index += Character.charCount(codePoint)
        }
        return result
    }

    private companion object {
        const val MAX_CODE_POINTS = 8192
    }
}
