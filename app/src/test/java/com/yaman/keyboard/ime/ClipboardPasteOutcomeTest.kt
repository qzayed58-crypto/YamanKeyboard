package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardPasteOutcomeTest {
    @Test fun failedCommitKeepsClipboardOpenForRetry() {
        val result = ClipboardPasteOutcome(
            insertedIntoApiKey = false,
            insertedIntoHost = false,
            insertedIntoReturnPanel = false,
        )

        assertFalse(result.insertionSucceeded)
        assertTrue(result.shouldKeepClipboardOpen)
        assertFalse(result.shouldDismissClipboard)
    }

    @Test fun failedOrThrowingCommitDoesNotReportSuccessOrLearnText() {
        var learned = false
        assertFalse(ClipboardPastePolicy.commitHostText(false, { false }) { learned = true })
        assertFalse(learned)
        assertFalse(ClipboardPastePolicy.commitHostText(false, { error("input connection failed") }) { learned = true })
        assertFalse(learned)
        var sensitiveLearned = false
        assertTrue(ClipboardPastePolicy.commitHostText(true, { true }) { sensitiveLearned = true })
        assertFalse(sensitiveLearned)
    }

    @Test fun successfulHostPasteDismissesClipboard() {
        var learned = false
        val inserted = ClipboardPastePolicy.commitHostText(false, { true }) { learned = true }
        val result = ClipboardPasteOutcome(
            insertedIntoApiKey = false,
            insertedIntoHost = inserted,
            insertedIntoReturnPanel = false,
        )

        assertTrue(learned)
        assertTrue(result.insertionSucceeded)
        assertFalse(result.shouldKeepClipboardOpen)
        assertTrue(result.shouldDismissClipboard)
    }

    @Test fun apiKeyAndReturnPanelKeepTheirOwningPanelOpen() {
        val apiKey = ClipboardPasteOutcome(true, false, false)
        val returnPanel = ClipboardPasteOutcome(false, false, true)

        assertTrue(apiKey.insertionSucceeded)
        assertFalse(apiKey.shouldDismissClipboard)
        assertTrue(returnPanel.insertionSucceeded)
        assertFalse(returnPanel.shouldDismissClipboard)
    }
}
