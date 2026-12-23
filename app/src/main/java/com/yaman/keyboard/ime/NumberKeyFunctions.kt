package com.yaman.keyboard.ime

/**
 * وظائف صف الأرقام بالنقر المطوّل ثلث ثانية (333ms).
 * نقرة قصيرة تكتب الرقم، والمطوّلة تنفّذ الوظيفة، وعلامة صغيرة
 * في زاوية الرقم العليا تدل عليها. هذا الملف منطق نقي قابل للاختبار؛
 * التنفيذ في YamanIME والعرض في KeyboardView.
 */
object NumberKeyFunctions {
    const val LONG_PRESS_MS = 333L

    enum class Function(val id: String, val cornerGlyph: String) {
        TRANSLATE("translate", "🌐"),
        COPY_ALL("copy_all", "⧉"),
        CUT("cut", "✂"),
        SELECT_ALL("select_all", "▦"),
        BACKGROUNDS("backgrounds", "🎨"),
        PASTE_LATEST("paste_latest", "📋"),
        UNDO_DELETE("undo_delete", "↩"),
        REDO_DELETE("redo_delete", "↪"),
        FONT("font", "Aa"),
        CONVERT_DIGITS("convert_digits", "١٢"),
    }

    private val byDigit = mapOf(
        1 to Function.TRANSLATE,
        2 to Function.COPY_ALL,
        3 to Function.CUT,
        4 to Function.SELECT_ALL,
        5 to Function.BACKGROUNDS,
        6 to Function.PASTE_LATEST,
        7 to Function.UNDO_DELETE,
        8 to Function.REDO_DELETE,
        9 to Function.FONT,
        0 to Function.CONVERT_DIGITS,
    )

    fun functionFor(digit: Int): Function? = byDigit[digit]

    /** رقم زر: 0-9 أو ٠-٩ أو ۰-۹، وإلا null. */
    fun digitOf(text: String): Int? {
        if (text.length != 1) return null
        val c = text[0]
        return when (c) {
            in '0'..'9' -> c - '0'
            in '٠'..'٩' -> c - '٠'
            in '۰'..'۹' -> c - '۰'
            else -> null
        }
    }

    /**
     * تحويل أرقام النص بين العربية ١٢٣ والإنجليزية 123:
     * إن وجدت أرقام عربية صارت إنجليزية، وإلا صارت الإنجليزية عربية.
     */
    fun convertDigits(text: String): String {
        val hasArabicDigits = text.any { it in '٠'..'٩' || it in '۰'..'۹' }
        return buildString(text.length) {
            for (c in text) {
                append(
                    when {
                        hasArabicDigits && c in '٠'..'٩' -> '0' + (c - '٠')
                        hasArabicDigits && c in '۰'..'۹' -> '0' + (c - '۰')
                        !hasArabicDigits && c in '0'..'9' -> '٠' + (c - '0')
                        else -> c
                    },
                )
            }
        }
    }

}

/**
 * هندسة تمرير قوائم الأرقام المنسدلة للأسفل (لغات 1 وخلفيات 5
 * وخطوط 9): القائمة داخل حدود اللوحة دائماً، وما زاد عن ارتفاعها
 * المرئي يُمرَّر بالسحب، فلا خلايا خارج الأسفل لا تُنقر. منطق نقي.
 */
object NumberPopupScroll {
    /** الارتفاع المرئي: المحتوى كله إن اتسع، وإلا ما يتسع تحت الأرقام. */
    fun visibleHeight(contentHeight: Float, availableHeight: Float): Float =
        minOf(contentHeight, availableHeight).coerceAtLeast(0f)

    fun maxScroll(contentHeight: Float, availableHeight: Float): Float =
        (contentHeight - visibleHeight(contentHeight, availableHeight)).coerceAtLeast(0f)

    fun clampScroll(scroll: Float, contentHeight: Float, availableHeight: Float): Float =
        scroll.coerceIn(0f, maxScroll(contentHeight, availableHeight))

    /** سحب تجاوز حد اللمس تمرير لا نقرة اختيار. */
    fun isScrollGesture(downY: Float, currentY: Float, touchSlop: Float): Boolean =
        kotlin.math.abs(currentY - downY) > touchSlop
}

/**
 * تراجع مرة واحدة عن آخر حذف، وإعادة مرة واحدة لما تُراجع عنه.
 * الحذف المتتابع السريع (إمساك زر الحذف) يُجمع حذفاً واحداً أخيراً
 * حتى يرجع كله مرة واحدة، وبعد الإرجاع يفرغ المحفوظ فلا سلسلة.
 */
class SingleShotDeleteUndo(private val mergeWindowMs: Long = 1_500L) {
    private var deletedText: String? = null
    private var deletedContext: String? = null
    private var lastDeleteAtMs: Long = Long.MIN_VALUE
    private var redoText: String? = null
    private var redoContext: String? = null

    fun recordDeleted(text: String, context: String, nowMs: Long) {
        if (text.isEmpty()) return
        val merge = deletedText != null && deletedContext == context &&
            nowMs - lastDeleteAtMs in 0..mergeWindowMs
        deletedText = if (merge) text + deletedText else text
        deletedContext = context
        lastDeleteAtMs = nowMs
        // حذف جديد يلغي إعادة قديمة.
        redoText = null
        redoContext = null
    }

    /** النص المحذوف أخيراً في هذا السياق، ويفرغ المحفوظ: مرة واحدة فقط. */
    fun undoOnce(context: String): String? {
        val text = deletedText ?: return null
        if (deletedContext != context) return null
        deletedText = null
        deletedContext = null
        redoText = text
        redoContext = context
        return text
    }

    /** إعادة الحذف الذي أُلغي بالتراجع، مرة واحدة فقط. */
    fun redoOnce(context: String): String? {
        val text = redoText ?: return null
        if (redoContext != context) return null
        redoText = null
        redoContext = null
        return text
    }

    fun clear() {
        deletedText = null
        deletedContext = null
        redoText = null
        redoContext = null
    }
}
