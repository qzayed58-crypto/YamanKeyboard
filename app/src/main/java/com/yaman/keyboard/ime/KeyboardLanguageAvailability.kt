package com.yaman.keyboard.ime

/** All supported keyboard languages ship inside the app and are available from first launch. */
internal object KeyboardLanguageAvailability {
    fun availableLanguageIds(): List<String> = Lang.builtInLanguageIds

    fun invalidate() = Unit
}
