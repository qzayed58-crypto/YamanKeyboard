package com.yaman.keyboard.ime

/** Device-local storage limits for the clipboard history; zero represents unlimited. */
internal object ClipboardHistoryCapacity {
    const val PREFERENCE_KEY = "clipboard_history_limit"
    const val DEFAULT_LIMIT = 100
    const val UNLIMITED = 0

    val options: List<Int> = listOf(10, 100, 1_000, UNLIMITED)

    fun normalize(value: Int): Int = value.takeIf { it in options } ?: DEFAULT_LIMIT

    fun <T> trimToLimit(entries: MutableList<T>, limit: Int, isPinned: (T) -> Boolean) {
        val normalizedLimit = normalize(limit)
        if (normalizedLimit == UNLIMITED) return
        while (entries.size > normalizedLimit) {
            val removeAt = entries.indexOfFirst { !isPinned(it) }
            if (removeAt < 0) break
            entries.removeAt(removeAt)
        }
    }
}
