package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JapaneseSuggestionInputStateTest {
    @Test
    fun nextPrefixUsesOnlyTextAfterTheAcceptedWordWithoutRequiringASpace() {
        val state = JapaneseSuggestionInputState()
        state.recordAccepted("昨日", "今日")

        val query = state.query("昨日今日かな")!!
        assertEquals("かな", query.prefix)
        assertEquals("昨日今日", query.contextBefore)
    }

    @Test
    fun deletingKanaShortensThePrefixWhilePreservingTheAcceptedContext() {
        val state = JapaneseSuggestionInputState()
        state.recordAccepted("昨日", "今日")
        state.query("昨日今日かな")

        val query = state.query("昨日今日か")!!
        assertEquals("か", query.prefix)
        assertEquals("昨日今日", query.contextBefore)
    }

    @Test
    fun movingBeforeTheAcceptedTextClearsTheBoundary() {
        val state = JapaneseSuggestionInputState()
        state.recordAccepted("昨日", "今日")

        assertNull(state.query("昨日の"))
        assertNull(state.query("昨日今日かな"))
    }
}
