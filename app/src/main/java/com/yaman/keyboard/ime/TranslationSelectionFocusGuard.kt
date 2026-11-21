package com.yaman.keyboard.ime

/**
 * Distinguishes selection callbacks caused by the IME's own translation output
 * from later selection changes initiated in the host editor.
 */
internal class TranslationSelectionFocusGuard(private val lifetimeMs: Long = 1_500L) {
    private data class Expected(val start: Int, val end: Int, val expiresAt: Long)

    private val expectedSelections = mutableListOf<Expected>()

    fun expect(start: Int, end: Int, nowMs: Long) {
        if (start < 0 || end < 0) return
        discardExpired(nowMs)
        expectedSelections += Expected(start, end, nowMs + lifetimeMs)
    }

    fun consumeIfExpected(start: Int, end: Int, nowMs: Long): Boolean {
        discardExpired(nowMs)
        val index = expectedSelections.indexOfFirst { it.start == start && it.end == end }
        if (index < 0) return false
        expectedSelections.removeAt(index)
        return true
    }

    fun clear() = expectedSelections.clear()

    private fun discardExpired(nowMs: Long) {
        expectedSelections.removeAll { it.expiresAt < nowMs }
    }
}
