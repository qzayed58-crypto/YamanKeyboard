package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineLoadGateTest {
    @Test
    fun redundantRequestCoalescesInsteadOfInvalidatingRunningLoad() {
        val gate = SuggestionEngineLoadGate()
        // Service creation starts the load; first keyboard show asks again
        // for the same enabled set. The second request must not discard
        // the in-flight result (the intermittent "no suggestions" bug).
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.START,
            gate.request(setOf("ar", "en"), emptyList()),
        )
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.COALESCED,
            gate.request(setOf("en", "ar"), emptyList()),
        )
        val pass = gate.beginPass(setOf("ar", "en"))
        assertEquals(setOf("ar", "en"), pass.enabledLanguageIds)
        assertFalse(gate.finishPass())
        assertFalse(gate.isInProgress())
    }

    @Test
    fun enabledSetChangeMidLoadQueuesExactlyOneFollowUpPass() {
        val gate = SuggestionEngineLoadGate()
        gate.request(setOf("ar"), emptyList())
        gate.beginPass(setOf("ar"))
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.RELOAD_QUEUED,
            gate.request(setOf("ar", "en"), emptyList()),
        )
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.RELOAD_QUEUED,
            gate.request(setOf("ar", "en"), emptyList()),
        )
        assertTrue(gate.finishPass())
        val pass = gate.beginPass(setOf("ar", "en"))
        assertEquals(setOf("ar", "en"), pass.enabledLanguageIds)
        assertFalse(gate.finishPass())
    }

    @Test
    fun priorityLanguageMidLoadIsCarriedIntoNextPass() {
        val gate = SuggestionEngineLoadGate()
        gate.request(setOf("ar"), emptyList())
        gate.beginPass(setOf("ar"))
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.RELOAD_QUEUED,
            gate.request(setOf("ar", "tr"), listOf("tr")),
        )
        assertTrue(gate.finishPass())
        assertEquals(listOf("tr"), gate.beginPass(setOf("ar", "tr")).priorityLanguageIds)
        assertFalse(gate.finishPass())
    }

    @Test
    fun abortUnwedgesGateAfterFailure() {
        val gate = SuggestionEngineLoadGate()
        gate.request(setOf("ar"), emptyList())
        gate.beginPass(setOf("ar"))
        gate.abort()
        assertFalse(gate.isInProgress())
        assertEquals(
            SuggestionEngineLoadGate.RequestOutcome.START,
            gate.request(setOf("ar"), emptyList()),
        )
    }

    @Test
    fun finishedEngineInstallsAndOnlyReloadsWhenEnabledSetMovedOn() {
        assertFalse(
            SuggestionEngineLoadGate.reloadNeededAfterInstall(setOf("ar", "en"), setOf("en", "ar")),
        )
        assertTrue(
            SuggestionEngineLoadGate.reloadNeededAfterInstall(setOf("ar"), setOf("ar", "en")),
        )
    }
}
