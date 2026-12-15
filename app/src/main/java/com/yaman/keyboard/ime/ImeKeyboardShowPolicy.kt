package com.yaman.keyboard.ime

import android.text.InputType

/** Fast, bounded retries for an actual host editor that has not shown the IME yet. */
internal object ImeKeyboardShowPolicy {
    const val RETRY_WINDOW_MS = 250L
    val retryDelaysMs: List<Long> = listOf(75L, 150L, 225L)

    fun isTextEntryInputType(inputType: Int): Boolean = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT,
        InputType.TYPE_CLASS_NUMBER,
        InputType.TYPE_CLASS_PHONE,
        InputType.TYPE_CLASS_DATETIME -> true
        else -> false
    }
}

/**
 * Guards against a self-triggered show/hide loop.
 *
 * Some hosts restart input (onStartInput with restarting=true, editor tool-type
 * updates, insets changes) when the keyboard window hides. Treating those
 * callbacks as a fresh editor tap re-requests show, the host restarts input
 * again on the next hide, and the keyboard flickers by itself. After the
 * window hides while an editor is still focused, only a genuine user tap on
 * the editor (onViewClicked) or a different editor may request show again.
 */
internal class EditorShowGuard {
    private var suppressedEditorIdentity: String? = null

    /** The keyboard window hid while [editorIdentity] was still focused. */
    fun onWindowHidden(editorIdentity: String?) {
        suppressedEditorIdentity = editorIdentity
    }

    /** The keyboard window is shown; any stale suppression no longer applies. */
    fun onWindowShown() {
        suppressedEditorIdentity = null
    }

    /** Focus left the editor entirely; the next focus is a fresh start. */
    fun onFinishInput() {
        suppressedEditorIdentity = null
    }

    /**
     * Whether a show request for [editorIdentity] may proceed. A genuine user
     * tap always may (and clears suppression); restart/tool-type callbacks may
     * not while the same editor is suppressed after a hide.
     */
    fun shouldRequestShow(editorIdentity: String, genuineUserTap: Boolean): Boolean {
        if (genuineUserTap) {
            suppressedEditorIdentity = null
            return true
        }
        return suppressedEditorIdentity != editorIdentity
    }

    fun isSuppressed(editorIdentity: String): Boolean =
        suppressedEditorIdentity == editorIdentity
}
