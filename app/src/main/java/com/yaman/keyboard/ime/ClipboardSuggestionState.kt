package com.yaman.keyboard.ime

/** Keeps a copied text suggestion pending for the next keyboard appearance only. */
internal class ClipboardSuggestionState {
    private var pendingText: String? = null
    var visibleText: String? = null
        private set
    private var typedSinceShown = false

    fun onClipboardCopied(text: String, keyboardVisible: Boolean) {
        if (text.isBlank()) {
            onClipboardUnavailable()
            return
        }
        pendingText = text
        if (keyboardVisible) {
            visibleText = pendingText
            pendingText = null
            typedSinceShown = false
        }
    }

    fun onKeyboardAppeared(allowSuggestion: Boolean = true): String? {
        visibleText = if (allowSuggestion) pendingText else null
        pendingText = null
        typedSinceShown = false
        return visibleText
    }

    fun onTypedInput() {
        if (visibleText != null) typedSinceShown = true
    }

    /** Clears the one-time suggestion after typed text is sent by an editor action. */
    fun onSent(): Boolean {
        if (!typedSinceShown) return false
        visibleText = null
        typedSinceShown = false
        return true
    }

    /** Also handles apps that send with their own button and clear the input field. */
    fun onHostInputCleared(inputIsEmpty: Boolean): Boolean {
        if (!inputIsEmpty) return false
        return onSent()
    }

    fun onPasted() {
        pendingText = null
        visibleText = null
        typedSinceShown = false
    }

    /** Never show a stale suggestion after a clip we cannot safely read. */
    fun onClipboardUnavailable() = onPasted()

    /** A displayed suggestion is never replayed after this keyboard appearance ends. */
    fun onKeyboardDismissed() {
        visibleText = null
        typedSinceShown = false
    }
}
