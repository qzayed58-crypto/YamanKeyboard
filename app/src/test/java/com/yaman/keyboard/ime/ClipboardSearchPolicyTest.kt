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

    @Test fun clipboardPagingShowsTenThenAddsOneHundredUntilHistoryEnds() {
        listOf(0, 10, 11, 100, 101, 250, 350).forEach { total ->
            val entries = (0 until total).toList()
            val comparator = compareByDescending<Int> { it }
            var visibleLimit = ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT
            while (true) {
                val visible = ClipboardHistoryDisplayPolicy.topEntries(entries, comparator, visibleLimit)
                assertEquals("Visible page size for $total entries at limit $visibleLimit", minOf(total, visibleLimit), visible.size)
                assertEquals(
                    "Visible entries are the newest ordered items for $total entries at limit $visibleLimit",
                    (total - 1 downTo (total - visible.size)).toList(),
                    visible,
                )
                val hasMore = ClipboardHistoryDisplayPolicy.hasMore(entries, visible.size)
                assertEquals("More button state for $total entries at limit $visibleLimit", total > visibleLimit, hasMore)
                if (!hasMore) break
                visibleLimit += ClipboardHistoryDisplayPolicy.ADDITIONAL_PAGE_SIZE
            }
        }
    }

    @Test fun clipboardSearchCoversTheWholeHistoryWithoutOpeningMore() {
        // البحث يصل إلى أقدم المنسوخات دون فتح زر المزيد أولاً.
        val items = (0 until 250).map { "نسخة رقم $it" to false }
        assertEquals(
            250,
            ClipboardHistoryDisplayPolicy.visibleLimitForSearch(
                query = "رقم 0",
                totalEntries = items.size,
                currentVisibleLimit = ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT,
            ),
        )
        assertEquals(listOf(0), ClipboardSearchPolicy.matchingIndices(items, "رقم 0"))
        // بلا بحث يبقى حد الصفحات كما هو.
        assertEquals(
            ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT,
            ClipboardHistoryDisplayPolicy.visibleLimitForSearch(
                query = "  ",
                totalEntries = items.size,
                currentVisibleLimit = ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT,
            ),
        )
    }

    @Test fun clipboardPageLimitAddsOneHundredAndStopsAtTheHistorySize() {
        assertEquals(110, ClipboardHistoryDisplayPolicy.nextVisibleLimit(10, 250))
        assertEquals(210, ClipboardHistoryDisplayPolicy.nextVisibleLimit(110, 250))
        assertEquals(250, ClipboardHistoryDisplayPolicy.nextVisibleLimit(210, 250))
        assertEquals(11, ClipboardHistoryDisplayPolicy.nextVisibleLimit(10, 11))
        assertEquals(0, ClipboardHistoryDisplayPolicy.nextVisibleLimit(10, 0))
    }
}
