package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardToolbarRenderCacheTest {
    @Test fun unchangedToolbarStateSkipsRebuildDuringOrdinaryTyping() {
        val cache = KeyboardToolbarRenderCache()
        val toolbar = signature(expanded = false)

        assertTrue(cache.shouldRender(toolbar))
        // The keyboard text and compact suggestion row may change, but the regular toolbar does not.
        assertFalse(cache.shouldRender(toolbar))
    }

    @Test fun expandedSuggestionTextUpdatesDoNotRebuildTheToolbar() {
        val cache = KeyboardToolbarRenderCache()
        val regularToolbar = signature(expanded = false)
        assertTrue(cache.shouldRender(regularToolbar))
        assertFalse(cache.shouldRender(regularToolbar))

        val expandedToolbar = signature(expanded = true)
        assertTrue(cache.shouldRender(expandedToolbar))
        // Candidate text is rebound in the existing TextViews, not by rebuilding the toolbar.
        assertFalse(cache.shouldRender(expandedToolbar))
    }

    @Test fun visibleToolbarStateChangesStillTriggerARefresh() {
        val cache = KeyboardToolbarRenderCache()
        val initial = signature(expanded = false)
        assertTrue(cache.shouldRender(initial))
        assertFalse(cache.shouldRender(initial))

        assertTrue(cache.shouldRender(initial.copy(selectedPanel = "settings")))
        assertTrue(cache.shouldRender(initial.copy(theme = "light")))
        assertTrue(cache.shouldRender(initial.copy(toolbarOrder = listOf("mic", "set"))))
        assertTrue(cache.shouldRender(initial.copy(micListening = true)))
    }

    @Test fun cacheCanBeInvalidatedWhenItsViewsAreReplaced() {
        val cache = KeyboardToolbarRenderCache()
        val toolbar = signature(expanded = false)
        assertTrue(cache.shouldRender(toolbar))
        assertFalse(cache.shouldRender(toolbar))

        cache.invalidate()

        assertTrue(cache.shouldRender(toolbar))
    }

    private fun signature(expanded: Boolean) = KeyboardToolbarRenderSignature(
        selectedPanel = null,
        googleSearchMode = false,
        toolbarOrder = listOf("set", "clip", "mic"),
        appLanguage = "ar",
        isArabic = true,
        theme = "default",
        micListening = false,
        keyboardLayoutId = "ar",
        expandedSuggestionsVisible = expanded,
    )
}
