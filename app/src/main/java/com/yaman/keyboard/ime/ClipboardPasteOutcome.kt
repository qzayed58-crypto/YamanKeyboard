package com.yaman.keyboard.ime

internal data class ClipboardPasteOutcome(
    val insertedIntoApiKey: Boolean,
    val insertedIntoHost: Boolean,
    val insertedIntoReturnPanel: Boolean,
) {
    val insertionSucceeded: Boolean
        get() = insertedIntoApiKey || insertedIntoHost || insertedIntoReturnPanel

    val shouldKeepClipboardOpen: Boolean
        get() = !insertionSucceeded

    val shouldDismissClipboard: Boolean
        get() = insertionSucceeded && !insertedIntoApiKey && !insertedIntoReturnPanel
}

internal object ClipboardPastePolicy {
    fun commitHostText(
        sensitiveInput: Boolean,
        commitText: () -> Boolean,
        learnAfterSuccess: () -> Unit,
    ): Boolean {
        val inserted = runCatching(commitText).getOrDefault(false)
        if (inserted && !sensitiveInput) runCatching(learnAfterSuccess)
        return inserted
    }
}
