package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSearchPolicyTest {
    @Test fun blankQueryReturnsTheWholeHistoryInItsOriginalOrder() {
        val items = listOf("First" to false, "Second" to true)
        assertEquals(listOf(0, 1), ClipboardSearchPolicy.matchingIndices(items, "  "))
    }

    @Test fun queryFiltersCopiedTextCaseInsensitivelyWithoutChangingHistoryOrder() {
        val items = listOf("Alpha note" to false, "Beta note" to true, "alpha copy" to false)
        assertEquals(listOf(0, 2), ClipboardSearchPolicy.matchingIndices(items, "ALPHA"))
    }

    @Test fun arabicSearchIgnoresDiacriticsAndTatweel() {
        val items = listOf("بِسْمِ اللَّهِ" to false, "الحمد لله" to true)
        assertEquals(listOf(0), ClipboardSearchPolicy.matchingIndices(items, "بسم الله"))
    }

    @Test fun precomputedNormalizationKeepsSearchResultsEquivalentForArabicLatinAndBlankQueries() {
        val items = listOf(
            "بِسْمِ اللَّـهِ" to false,
            "Alpha NOTE" to true,
            "ملاحظة أخرى" to false,
            "alpha copy" to false,
        )
        val normalized = ClipboardSearchPolicy.normalizedTexts(items)
        listOf("بسم الله", "ALPHA", "ملاحظة", "  ", "missing").forEach { query ->
            assertEquals(
                "Cached text normalization keeps the same history order for query: $query",
                ClipboardSearchPolicy.matchingIndices(items, query),
                ClipboardSearchPolicy.matchingIndices(items, normalized, query),
            )
        }
    }

    @Test fun searchSuggestionsKeepFourNonblankDistinctEntries() {
        assertEquals(listOf("one", "two", "three", "four"), ClipboardSearchPolicy.suggestions(
            listOf("one", "", "two", "one", "three", "four", "five"),
        ))
        assertTrue(ClipboardSearchPolicy.suggestions(emptyList()).isEmpty())
    }

    @Test fun automaticReturnIsOffByDefaultSoClipboardPasteKeepsThePanelOpen() {
        assertFalse(ClipboardPastePanelPolicy.shouldReturnToKeyboard(
            autoReturn = false,
            returnPanel = null,
        ))
    }

    @Test fun enablingAutomaticReturnReturnsToKeyboardAfterAnyClipboardPaste() {
        assertTrue(ClipboardPastePanelPolicy.shouldReturnToKeyboard(
            autoReturn = true,
            returnPanel = null,
        ))
    }

    @Test fun originatingPanelDoesNotOverrideAutomaticReturnWhenDisabled() {
        assertFalse(ClipboardPastePanelPolicy.shouldReturnToKeyboard(
            autoReturn = false,
            returnPanel = "translate",
        ))
    }

    @Test fun automaticReturnDefaultsOffAndIsNotSyncable() {
        assertFalse(KeyboardPreferences().clipboardAutoReturn)
        assertFalse(ClipboardPastePanelPolicy.DEFAULT_AUTO_RETURN)
        assertEquals("clipboard_auto_return", ClipboardPastePanelPolicy.PREFERENCE_KEY)
        assertFalse(ImeSyncPolicy.isSyncablePreference(ClipboardPastePanelPolicy.PREFERENCE_KEY))
    }

    @Test fun toolbarSearchToggleClosesOnlyAnOpenIndependentSearchSession() {
        assertTrue(ToolbarSearchTogglePolicy.shouldCloseSearch(activePanel = "google", searchSessionActive = true))
        assertFalse(ToolbarSearchTogglePolicy.shouldCloseSearch(activePanel = "google", searchSessionActive = false))
        assertFalse(ToolbarSearchTogglePolicy.shouldCloseSearch(activePanel = "clip", searchSessionActive = true))
    }

    @Test fun clipboardBodyHeightIncludesTheToolbarWithinSixtyPercentScreenCap() {
        val bodyHeight = ClipboardPanelLayoutPolicy.bodyHeight(
            screenHeightPx = 1_000,
            fixedHeaderHeightPx = 80,
            requestedBodyHeightPx = 700,
        )
        assertEquals(520, bodyHeight)
        assertEquals(600, bodyHeight + 80)
    }

    @Test fun clipboardBodyNeverExceedsTheSixtyPercentCapOnShortScreens() {
        val bodyHeight = ClipboardPanelLayoutPolicy.bodyHeight(
            screenHeightPx = 400,
            fixedHeaderHeightPx = 120,
            requestedBodyHeightPx = 300,
        )
        assertEquals(120, bodyHeight)
        assertEquals(240, bodyHeight + 120)
    }
}
