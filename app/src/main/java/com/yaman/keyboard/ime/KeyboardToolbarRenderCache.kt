package com.yaman.keyboard.ime

/** Values that require rebuilding the toolbar belong here; suggestion text is rebound in place. */
internal data class KeyboardToolbarRenderSignature(
    val selectedPanel: String?,
    val googleSearchMode: Boolean,
    val toolbarOrder: List<String>,
    val appLanguage: String,
    val isArabic: Boolean,
    val theme: String,
    val micListening: Boolean,
    val keyboardLayoutId: String,
    val expandedSuggestionsVisible: Boolean,
    val chineseSuggestionsHasMore: Boolean = false,
    val systemVoiceButtonMode: SystemVoiceButtonMode = SystemVoiceButtonMode.CONTINUOUS,
    val voiceProvider: String = "android",
    val searchAssistant: String? = null,
)

/** Keeps the toolbar's existing Views when a refresh changes only host text or suggestions. */
internal class KeyboardToolbarRenderCache {
    private var renderedSignature: KeyboardToolbarRenderSignature? = null

    fun shouldRender(signature: KeyboardToolbarRenderSignature): Boolean {
        if (renderedSignature == signature) return false
        renderedSignature = signature
        return true
    }

    fun invalidate() {
        renderedSignature = null
    }
}
