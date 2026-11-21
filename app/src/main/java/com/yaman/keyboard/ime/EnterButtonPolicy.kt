package com.yaman.keyboard.ime

import android.view.inputmethod.EditorInfo

internal object EnterButtonPolicy {
    fun translationSourceLanguage(text: String, fallbackLanguage: Lang): Lang {
        val letters = text.filter(Char::isLetter)
        val arabicLetters = letters.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }
        val latinLetters = letters.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
        return when {
            arabicLetters > latinLetters -> Lang.AR
            latinLetters > arabicLetters -> Lang.EN
            else -> fallbackLanguage
        }
    }

    fun label(translationPanelOpen: Boolean, inputLanguage: Lang, editorAction: Int): String {
        if (translationPanelOpen) return if (inputLanguage == Lang.AR) "تم" else "Done"
        return when (editorAction and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            else -> "⏎"
        }
    }

    fun shouldPerformEditorAction(
        translationPanelOpen: Boolean,
        editorAction: Int,
        noEnterAction: Boolean,
        multiline: Boolean,
    ): Boolean = !translationPanelOpen && !noEnterAction && !multiline &&
        editorAction != EditorInfo.IME_ACTION_NONE &&
        editorAction != EditorInfo.IME_ACTION_UNSPECIFIED &&
        editorAction != EditorInfo.IME_ACTION_DONE
}
