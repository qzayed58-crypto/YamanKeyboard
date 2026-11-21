package com.yaman.keyboard.ime

/** Keeps translation input until a successful send or the host clears its sent message. */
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

    fun shouldFinishAfterDone(panelOpen: Boolean, translatedOutput: String?): Boolean =
        panelOpen && !translatedOutput.isNullOrBlank()

    /** Delete only the known translated text immediately before a collapsed host cursor. */
    fun translationOutputClearLength(
        translationInput: String,
        translatedOutput: String,
        textBeforeCursor: String?,
        hostSelectionCollapsed: Boolean,
    ): Int = if (
        translationInput.isNotEmpty() && translatedOutput.isNotEmpty() &&
        hostSelectionCollapsed && textBeforeCursor == translatedOutput
    ) translatedOutput.length else 0
}
