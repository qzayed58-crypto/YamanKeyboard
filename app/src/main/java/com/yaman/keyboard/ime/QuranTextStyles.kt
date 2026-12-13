package com.yaman.keyboard.ime

/** Selects Quran display and insertion orthography; Uthmani remains the search source. */
object QuranTextStyles {
    const val PREFERENCE_KEY = "quran_text_style"
    const val UTHMANI = "uthmani"
    const val SIMPLE = "simple"
    const val DEFAULT_STYLE = UTHMANI

    fun normalize(value: String?): String = when (value) {
        UTHMANI, SIMPLE -> value
        else -> DEFAULT_STYLE
    }

    fun isSimple(value: String?): Boolean = normalize(value) == SIMPLE
}
