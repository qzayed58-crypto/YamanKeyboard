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
        SEARCH("search", "🔍"),
        // علامة 9 الافتراضية Aa، وفي العربية ع، في fontCornerGlyph.
        FONT("font", "Aa"),
        // علامة الصفر تدل على صيغة صف الأرقام الأخرى التي سيبدّل
        // إليها النقر المطوّل: ٠١ إن كان الصف إنجليزياً و01 إن عربياً.
        TOGGLE_DIGIT_ROW("convert_digits", "٠١"),
    }

    private val byDigit = mapOf(
        1 to Function.TRANSLATE,
        2 to Function.COPY_ALL,
        3 to Function.CUT,
        4 to Function.SELECT_ALL,
        5 to Function.BACKGROUNDS,
        6 to Function.PASTE_LATEST,
        7 to Function.UNDO_DELETE,
        8 to Function.SEARCH,
        9 to Function.FONT,
        0 to Function.TOGGLE_DIGIT_ROW,
    )

    fun functionFor(digit: Int): Function? = byDigit[digit]

    /**
     * صيغة رقم في صف الأرقام نفسه: عربية ٠١٢٣٤٥٦٧٨٩ أو إنجليزية
     * 0123456789. النقر المطوّل على الصفر يبدّل الصف كله بينهما
     * ذهاباً وإياباً، ولا يغيّر نص مكان الإدخال أبداً، والنقرة
     * القصيرة على أي رقم تكتبه بصيغة الصف الحالية.
     */
    fun digitLabel(digit: Int, arabicRow: Boolean): String =
        if (arabicRow) ('٠' + digit).toString() else digit.toString()

    /**
     * صيغة أرقام التخطيط الحالي: صف الأرقام بصيغة زر الصفر،
     * وأرقام صفحة الرموز دائماً عكسها، فالصف عربي ٠١٢٣٤
     * والرموز إنجليزية 01234 أو العكس، ولا صفان بصيغة واحدة.
     */
    fun effectiveArabicDigitRow(arabicDigitRow: Boolean, symbolsLayout: Boolean): Boolean =
        if (symbolsLayout) !arabicDigitRow else arabicDigitRow

    /** علامة زاوية الصفر: صيغة الصف الأخرى التي سيبدّل إليها. */
    fun digitRowCornerGlyph(arabicRow: Boolean): String =
        if (arabicRow) "01" else "٠١"

    /** علامة زاوية الرقم 9 بحسب لغة اللوحة: عربية ع، ولاتينية Aa. */
    fun fontCornerGlyph(languageId: String): String =
        if (languageId == "ar") "ع" else "Aa"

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
 * تراجع مرة واحدة عن آخر حذف بالرقم 7. الحذف المتتابع السريع (إمساك زر الحذف) يُجمع
 * حذفاً واحداً أخيراً حتى يرجع كله مرة واحدة، وبعد الإرجاع يفرغ
 * المحفوظ فلا سلسلة.
 */
class SingleShotDeleteUndo(private val mergeWindowMs: Long = 1_500L) {
    private var deletedText: String? = null
    private var deletedContext: String? = null
    private var lastDeleteAtMs: Long = Long.MIN_VALUE

    fun recordDeleted(text: String, context: String, nowMs: Long) {
        if (text.isEmpty()) return
        val merge = deletedText != null && deletedContext == context &&
            nowMs - lastDeleteAtMs in 0..mergeWindowMs
        deletedText = if (merge) text + deletedText else text
        deletedContext = context
        lastDeleteAtMs = nowMs
    }

    /** النص المحذوف أخيراً في هذا السياق، ويفرغ المحفوظ: مرة واحدة فقط. */
    fun undoOnce(context: String): String? {
        val text = deletedText ?: return null
        if (deletedContext != context) return null
        deletedText = null
        deletedContext = null
        return text
    }

    fun clear() {
        deletedText = null
        deletedContext = null
    }
}

