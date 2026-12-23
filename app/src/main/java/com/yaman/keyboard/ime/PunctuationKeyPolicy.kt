package com.yaman.keyboard.ime

/**
 * The punctuation key next to the space bar (comma by default, other marks on long press)
 * shows the mark the user used last; the displaced marks move into its long-press popup.
 */
internal object PunctuationKeyPolicy {
    private const val KEY_INDEX = 2

    private fun punctuationKey(layout: KeyboardLayout): Key? {
        val row = layout.rows.lastOrNull() ?: return null
        if (row.size != 6) return null
        if (row[3].action != KeyAction.Space) return null
        val key = row[KEY_INDEX]
        if (key.special || key.action !is KeyAction.Text || key.popup.isEmpty()) return null
        return key
    }

    /** Marks reachable from the punctuation key of the base [layout] (default mark first). */
    fun marks(layout: KeyboardLayout): List<String> =
        punctuationKey(layout)?.let { listOf(it.label) + it.popup } ?: emptyList()

    fun apply(layout: KeyboardLayout, last: String?): KeyboardLayout {
        if (last == null) return layout
        val key = punctuationKey(layout) ?: return layout
        val all = listOf(key.label) + key.popup
        if (last !in all || last == key.label) return layout
        val newKey = key.copy(label = last, action = KeyAction.Text(last), popup = all.filter { it != last })
        val row = layout.rows.last().toMutableList().also { it[KEY_INDEX] = newKey }
        return KeyboardLayout(layout.id, layout.rows.dropLast(1) + listOf(row))
    }
}

/**
 * تبديل الألف أثناء الكتابة العربية:
 * - ءء -> إ
 * - ااا -> آ، فالألف الممدودة تساوي ثلاثة ألف لا اثنين، وتبقى اا كما هي.
 * - ووو -> ؤ، الواو التي عليها همزة بثلاث واوات، وتبقى وو كما هي.
 * - ىى -> ئ، الألف المقصورة مرتين تساوي ألفاً مقصورة عليها همزة.
 * [textBeforeCursor] آخر حرفين قبل المؤشر.
 */
internal object ArabicAlefSwapPolicy {
    fun replacement(typed: String, textBeforeCursor: String?): String? = when {
        textBeforeCursor.isNullOrEmpty() -> null
        typed == "ء" && textBeforeCursor.endsWith("ء") -> "إ"
        typed == "ا" && textBeforeCursor == "اا" -> "آ"
        typed == "و" && textBeforeCursor == "وو" -> "ؤ"
        typed == "ى" && textBeforeCursor.endsWith("ى") -> "ئ"
        else -> null
    }

    /** كم حرفاً يحذف قبل المؤشر عند التبديل: حرفان قبل آ وؤ، وحرف واحد قبل إ وئ. */
    fun deleteCount(replacement: String): Int = if (replacement == "آ" || replacement == "ؤ") 2 else 1
}
