package com.yaman.keyboard.ime

/** Tracks one clipboard suggestion until it is used, ignored, or older than one minute. */
internal class ClipboardSuggestionState(
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    companion object {
        const val MAX_AGE_MILLIS = 60_000L
    }

    private var pendingText: String? = null
    private var visibleTextValue: String? = null
    private var expiresAtMillis: Long? = null
    private var typedSinceShown = false

    var visibleText: String?
        get() {
            expireIfStale()
            return visibleTextValue
        }
        private set(value) {
            visibleTextValue = value
        }

    fun onClipboardCopied(
        text: String,
        keyboardVisible: Boolean,
        ageAtObservationMillis: Long = 0L,
    ) {
        clearSuggestion()
        val age = ageAtObservationMillis.coerceAtLeast(0L)
        if (text.isBlank() || age > MAX_AGE_MILLIS) return

        expiresAtMillis = nowMillis() + (MAX_AGE_MILLIS - age)
        pendingText = text
        if (keyboardVisible) {
            visibleText = pendingText
            pendingText = null
            typedSinceShown = false
        }
    }

    fun onKeyboardAppeared(allowSuggestion: Boolean = true): String? {
        if (!allowSuggestion) {
            clearSuggestion()
            return null
        }
        if (expireIfStale()) return null
        visibleText = pendingText
        pendingText = null
        typedSinceShown = false
        return visibleText
    }

    /** A different key or UI action means the one-time clipboard suggestion was ignored. */
    fun onSuggestionIgnored() = clearSuggestion()

    fun onTypedInput() {
        if (visibleText != null) typedSinceShown = true
    }

    /** Clears the one-time suggestion after typed text is sent by an editor action. */
    fun onSent(): Boolean {
        if (!typedSinceShown) return false
        clearSuggestion()
        return true
    }

    /** Also handles apps that send with their own button and clear the input field. */
    fun onHostInputCleared(inputIsEmpty: Boolean): Boolean {
        if (!inputIsEmpty) return false
        return onSent()
    }

    fun onPasted() = clearSuggestion()

    /** Never show a stale suggestion after a clip we cannot safely read. */
    fun onClipboardUnavailable() = clearSuggestion()

    /** Returns the time until the suggestion must be removed, or null when nothing is pending. */
    fun millisUntilExpiry(): Long? {
        if (expireIfStale()) return null
        if (pendingText == null && visibleTextValue == null) return null
        val expiresAt = expiresAtMillis ?: return null
        // Keep the exact 60-second boundary valid; expire immediately after it.
        return (expiresAt - nowMillis() + 1L).coerceAtLeast(1L)
    }

    /** Expires pending and visible text together; returns true only when something was removed. */
    fun expireIfStale(): Boolean {
        if (pendingText == null && visibleTextValue == null) return false
        val expiresAt = expiresAtMillis ?: return false
        if (nowMillis() <= expiresAt) return false
        clearSuggestion()
        return true
    }

    /** A displayed suggestion is never replayed after this keyboard appearance ends. */
    fun onKeyboardDismissed() = clearSuggestion()

    private fun clearSuggestion() {
        pendingText = null
        visibleText = null
        expiresAtMillis = null
        typedSinceShown = false
    }
}
