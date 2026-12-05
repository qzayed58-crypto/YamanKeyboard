package com.yaman.keyboard.ime

/** Selects only the Quran's displayed orthography; Uthmani remains the authoritative source text. */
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
