package com.yaman.keyboard.ime

/** Resets only after the translated output was present and the host cleared its message field. */
internal object TranslationDraftPolicy {
    fun shouldKeepPanelOpen(panelOpen: Boolean, restarting: Boolean, sameEditor: Boolean): Boolean =
        panelOpen && (restarting || sameEditor)

    fun shouldKeepPanelVisibleForHostInput(panelOpen: Boolean, translationInputFocused: Boolean): Boolean =
        panelOpen && !translationInputFocused

    fun shouldClearAfterSend(
        panelOpen: Boolean,
        translatedOutput: String,
        hostText: String?,
        selectionCollapsed: Boolean,
    ): Boolean = panelOpen && translatedOutput.isNotBlank() && selectionCollapsed && hostText != null && hostText.isEmpty()
}
