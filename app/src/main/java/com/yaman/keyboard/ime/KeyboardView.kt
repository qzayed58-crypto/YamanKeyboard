package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * قائمة اللغة المؤقتة من زر اللغة: كل لغات إعدادات اللوحة دون
 * المفعّلة أصلاً، أسماؤها بلغة نظام الهاتف فقط، أربعة في كل صف.
 * اختيارها لا يفعّلها في الإعدادات؛ تبقى مؤقتة حتى النقر على زر
 * اللغة فيغلقها وتعود اللوحة إلى لغتها العادية السابقة.
 */
internal object TemporaryLanguagePolicy {
    const val COLUMNS = 4

    fun options(
        availableLanguageIds: List<String>,
        enabledLanguageIds: List<String>,
        systemLanguage: String,
    ): List<EnabledLanguagePopupItem> = enabledLanguagePopupItems(
        availableLanguageIds.filterNot { it in enabledLanguageIds },
        systemLanguage,
    )

    fun rows(optionCount: Int): Int =
        if (optionCount <= 0) 0 else (optionCount + COLUMNS - 1) / COLUMNS

    /**
     * اللغة المؤقتة بكامل صلاحيات المفعّلة ما دامت تعمل: اقتراحاتها
     * وتعلمها وخطها واتجاهها وكل وظائفها، كأنها مفعّلة تماماً.
     * لا فرق إلا أنها لا تُحفظ مفعّلة في الإعدادات، وزر اللغة
     * المتشبع يغلقها ويعيد العادية.
     */
    fun isFullyActive(
        languageId: String,
        enabledLanguageIds: List<String>,
        temporaryReturnLanguageId: String?,
    ): Boolean = languageId in enabledLanguageIds || temporaryReturnLanguageId != null
}

/**
 * حساسية اللمس وسرعته: النقرة العرضية تكتب ولا تضيع.
 * اللمس في فجوة بين مفتاحين يذهب لأقرب مفتاح، والانزلاق عن
 * المفتاح يعيد التوجيه للمفتاح الذي تحته الإصبع بدل إلغاء
 * الضغطة، والإصبع الثاني أثناء الكتابة السريعة يكتب فوراً.
 * مطوّلة الحرف لا تفتح الاختصارات إلا بعد 450 مللي ثانية،
 * فالإمساك العرضي الأقصر من ذلك يكتب الحرف عند الرفع كالنقرة.
 * مطوّلة الأرقام وزر اللغة تبقى 333 كما قرر المستخدم.
 */
internal object KeyTouchSensitivityPolicy {
    const val LETTER_LONG_PRESS_MS = 450L

    /** أقرب مستطيل لنقطة داخل توسعة [expandPx] حوله، أو -1. */
    fun nearestRectIndex(
        rects: List<FloatArray>, x: Float, y: Float, expandPx: Float,
    ): Int {
        var best = -1
        var bestDistance = Float.MAX_VALUE
        rects.forEachIndexed { index, r ->
            val dx = when {
                x < r[0] -> r[0] - x
                x > r[2] -> x - r[2]
                else -> 0f
            }
            val dy = when {
                y < r[1] -> r[1] - y
                y > r[3] -> y - r[3]
                else -> 0f
            }
            if (dx <= expandPx && dy <= expandPx && dx + dy < bestDistance) {
                bestDistance = dx + dy
                best = index
            }
        }
        return best
    }

    fun isAccidentalHold(heldMs: Long): Boolean = heldMs < LETTER_LONG_PRESS_MS
}

internal fun fittedKeyboardLabelTextSize(baseSize: Float, measuredWidth: Float, availableWidth: Float): Float =
    if (measuredWidth <= availableWidth || measuredWidth <= 0f || availableWidth <= 0f) baseSize
    else baseSize * availableWidth / measuredWidth

/** Custom-drawn key grid. Supports alternatives, repeated delete and swipe-to-switch on Space. */
class KeyboardView(context: android.content.Context) : View(context) {

    interface Listener {
        fun onKey(action: KeyAction)
        fun pinyinToneVariantsFor(base: String): List<String> = pinyinToneVariants(base)
        fun pinyinToneVariantsForCurrentInput(): List<String> = emptyList()
        fun onPinyinToneSelected(index: Int) {}
        fun onKeyLongPress(action: KeyAction, behavior: KeyLongPressAction)
        fun onKeyLongPressEnded(action: KeyAction, behavior: KeyLongPressAction, cancelled: Boolean) {}
        /** نقرة مطوّلة على shift: كابيتال ثابت حتى النقر مرة أخرى. */
        fun onShiftLongPress() {}
        fun onLanguageSelected(languageId: String) {}
        fun onLetterLongPress(letter: String, variants: List<String>, centerXInWindow: Int, topInWindow: Int)
        fun onHarakatDismissed() { onKey(KeyAction.SwitchHarakat) }
        /** نقرة مطوّلة ثلث ثانية على رقم: وظيفته في NumberKeyFunctions. */
        fun onNumberLongPress(digit: Int) {}
        /** اختيار خلفية من قائمة الرقم 5 المنسدلة للأسفل. */
        fun onNumberBackgroundSelected(themeId: String) {}
        /** اختيار لغة من قائمة الرقم 9 المنسدلة للأسفل لترجمة نص الإدخال. */
        fun onNumberLanguageSelected(languageCode: String) {}
        /** اختيار خط من قائمة الرقم 1 المنسدلة للأسفل. */
        fun onNumberFontSelected(fontId: String) {}
        /** اختيار لغة مؤقتة من قائمة زر اللغة المطوّلة. */
        fun onTemporaryLanguageSelected(languageId: String) {}
    }
    private class KeyRect(val key: Key, val rowIndex: Int, val colIndex: Int, val rect: RectF)
    private data class HarakatCell(val mark: String, val row: Int, val bounds: RectF)
    private data class HarakatPalette(val bounds: RectF, val cells: List<HarakatCell>) {
        fun itemAt(x: Float, y: Float): Int? {
            if (!bounds.contains(x, y)) return null
            val index = cells.indexOfFirst { it.bounds.contains(x, y) }
            return index.takeIf { it >= 0 }
        }
    }

    var listener: Listener? = null
    private var afterNextDraw: (() -> Unit)? = null

    fun runAfterNextDraw(callback: () -> Unit) {
        afterNextDraw = callback
        invalidate()
    }

    fun cancelAfterNextDraw() {
        afterNextDraw = null
    }

    var layout: KeyboardLayout = KeyboardLayouts.english
        set(v) {
            val changed = field !== v
            field = v
            if (changed) { rects = emptyList(); cancelPress(); requestLayout(); invalidate() }
        }
    var shift: ShiftState = ShiftState.OFF
        set(v) { if (field != v) { field = v; invalidate() } }
    var enterLabel: String = "⏎"
        set(v) { if (field != v) { field = v; invalidate() } }
    var spaceLabel: String = ""
        set(v) { if (field != v) { field = v; invalidate() } }
    var nextSpaceLabel: String = ""
        set(v) { if (field != v) { field = v; invalidate() } }
    var previousSpaceLabel: String = ""
        set(v) { if (field != v) { field = v; invalidate() } }
    var languageSwitchEnabled: Boolean = true
    // لغة الحروف الحالية؛ في قسم الرموز معرف التخطيط "symbols" لا يصلح لحساب اللغة التالية.
    var currentLanguageId: String = "en"
    var harakatPopupVisible: Boolean = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var preferences: KeyboardPreferences = KeyboardPreferences()
        set(v) {
            if (field == v) return
            field = v
            KeySounds.prepare(context, v.keySound)
            rects = emptyList()
            requestLayout()
            invalidate()
        }
    private var backgroundWallpaper: KeyboardWallpaperDrawable? = null
    internal var backgroundImage: Bitmap? = null
        set(value) {
            field = value
            backgroundWallpaper = value?.let(::KeyboardWallpaperDrawable)
            photoBackgroundVisible = value != null
        }
    internal var backgroundColor: Int? = null
        set(value) { field = value; invalidate() }
    internal var photoBackgroundVisible: Boolean = false
        set(value) { field = value; invalidate() }

    private var rects: List<KeyRect> = emptyList()
    private var pressed: KeyRect? = null
    private var activePointerId: Int = -1
    private var repeating = false
    private var popupItems: List<String> = emptyList()
    private var languagePopupIds: List<String> = emptyList()
    private var popupIndex = 0
    private var popupLeft = 0f
    private var popupTop = 0f
    private var activeLongPressAction: KeyAction? = null
    private var activeLongPressBehavior: KeyLongPressAction? = null
    private var activeLongPressUndo = false
    private var pinyinTonePopupItems: List<String> = emptyList()
    private var pinyinTonePressedIndex: Int? = null
    private var pinyinToneTouchActive = false
    private var longPressHandled = false
    private var repeatIntervalMs = KeyboardTiming.BACKSPACE_REPEAT_INTERVAL_MS
    private var harakatTouchActive = false
    private var dismissingHarakatTouch = false
    private var pressedHarakatIndex: Int? = null
    // قوائم الأرقام 1 (الخطوط) و5 (الخلفيات) و9 (لغات الترجمة)
    // المنسدلة للأسفل كقائمة التشكيل حجماً وطريقة، لكن التشكيل يظهر
    // للأعلى وهذه للأسفل لأن الأرقام في الأعلى. نقرة على خيار تختاره
    // وتغلق القائمة وتطبّقه، والنقر خارجها يغلقها، والسحب يمرّرها
    // داخل حدود اللوحة إن كثرت خياراتها (جميع لغات الترجمة).
    var backgroundOptions: List<Pair<String, String>> = emptyList()
    /** حقول المفاتيح السرية داخل اللوحة: لا تُنطق حروفها. */
    var muteSpeech: () -> Boolean = { false }

    /** كلمات المرور وحقول البريد والروابط لا تُنطق حروفها. */
    private fun isPrivateField(): Boolean {
        var current: android.content.Context? = context
        while (current is android.content.ContextWrapper) {
            if (current is android.inputmethodservice.InputMethodService) {
                return isSensitiveInputType(current.currentInputEditorInfo?.inputType ?: 0)
            }
            current = current.baseContext
        }
        return false
    }

    var currentBackgroundId: String = ""
    var languageOptions: List<Pair<String, String>> = emptyList()
    var currentLanguageCode: String = ""
    var fontOptions: List<Pair<String, String>> = emptyList()
    var currentFontId: String = ""
    // لغات مؤقتة من زر اللغة: دون المفعّلة، أربعة في كل صف.
    var temporaryLanguageOptions: List<Pair<String, String>> = emptyList()
    // لغة مؤقتة تعمل: زر اللغة يظل متشبع اللون حتى النقر عليه فيغلقها.
    var temporaryLanguageActive: Boolean = false
        set(v) { if (field != v) { field = v; invalidate() } }
    // علامة زاوية الرقم 1: ع في العربية وAa في اللاتينية.
    var oneCornerGlyph: String = "Aa"
        set(v) { if (field != v) { field = v; invalidate() } }
    private var numberPopupKind = 0 // 0 لا قائمة، 1 خلفيات، 2 لغات ترجمة، 3 خطوط، 4 لغات مؤقتة
    private var numberPopupAnchor: RectF? = null
    private var numberPopupTouchActive = false
    private var pressedNumberPopupIndex: Int? = null
    private var numberPopupScrollY = 0f
    private var numberPopupDownY = 0f
    private var numberPopupDownScrollY = 0f
    private var numberPopupScrolling = false
    private var spaceStartX: Float? = null
    private var spaceSwitched = false
    private var spaceSwipeTargetLabel: String? = null

    private val h = Handler(Looper.getMainLooper())
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    // تدرّج الخلفية مخزّن بمقاسه ولونيه، فلا يُنشأ عند كل رسم.
    private var cachedGradient: LinearGradient? = null
    private var cachedGradientKey: Long = 0L
    // مسار زخرفة ومقاييس خط يُعاد استعمالهما بدل نحو 400 تخصيص
    // مسار وتخصيص مقاييس لكل مفتاح عند كل رسم.
    private val ornamentPath = Path()
    private val reusableFontMetrics = Paint.FontMetrics()

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private val keyH get() = dp(preferences.keyHeight.toFloat())
    private val pad get() = dp(4f)
    private val gap get() = dp(preferences.keyGap.toFloat())
    private val popupItemW: Float
        get() = if (languagePopupIds.isNotEmpty()) {
            minOf(dp(72f), ((width - dp(16f)) / languagePopupIds.size.coerceAtLeast(1)).coerceAtLeast(dp(24f)))
        } else dp(44f)
    private val popupItemH get() = if (languagePopupIds.isNotEmpty()) minOf(keyH, dp(44f)) else keyH

    private fun displayCase(text: String): String = uppercaseForLanguage(text, Lang.fromId(layout.id))

    private fun popupOptions(key: Key): List<String> {
        val uppercase = shift != ShiftState.OFF && layout.id != "ar"
        val display: (String) -> String = { if (uppercase) displayCase(it) else it }
        val rawBaseCharacter = (key.action as? KeyAction.Text)?.text ?: key.label
        if (layout.id == "ja") return JapaneseKanaVariantPolicy.optionsFor(rawBaseCharacter)
        val baseCharacter = display(rawBaseCharacter)
        return key.popup.map(display).filterNot { it == baseCharacter }.distinct()
    }

    private fun showEnabledLanguagesPopup(keyRect: RectF) {
        val systemLanguage = resources.configuration.locales[0]?.language ?: java.util.Locale.getDefault().language
        val languages = enabledLanguagePopupItems(preferences.enabledKeyboardLanguages, systemLanguage)
        if (languages.size < 2) return
        languagePopupIds = languages.map { it.id }
        popupItems = languages.map { it.label }
        popupIndex = languages.indexOfFirst { it.id == currentLanguageId }.coerceAtLeast(0)
        val total = popupItems.size * popupItemW
        popupLeft = (keyRect.centerX() - total / 2 - dp(8f)).coerceIn(0f, (width - total).coerceAtLeast(0f))
        popupTop = (keyRect.top - popupItemH - dp(6f)).coerceAtLeast(0f)
    }

    private val longPress = Runnable {
        val p = pressed ?: return@Runnable
        val digit = digitOfKey(p.key, p.rowIndex)
        if (digit != null) {
            // مطوّلة الرقم ثلث ثانية تنفّذ وظيفته، ولا تكتب الرقم عند الرفع.
            longPressHandled = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            when (digit) {
                5, 1, 9 -> {
                    numberPopupKind = when (digit) { 5 -> 1; 9 -> 2; else -> 3 }
                    numberPopupAnchor = RectF(p.rect)
                    numberPopupScrollY = 0f
                    numberPopupScrolling = false
                }
                else -> listener?.onNumberLongPress(digit)
            }
            invalidate()
            return@Runnable
        }
        if (isLetterKey(p.key)) {
            longPressHandled = true
            if (layout.id == "ja") {
                popupItems = popupOptions(p.key)
                languagePopupIds = emptyList()
                if (popupItems.isNotEmpty()) {
                    popupIndex = 0
                    val total = popupItems.size * popupItemW
                    popupLeft = (p.rect.centerX() - total / 2).coerceIn(0f, (width - total).coerceAtLeast(0f))
                    popupTop = (p.rect.top - keyH - dp(6f)).coerceAtLeast(0f)
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                invalidate()
                return@Runnable
            }
            val location = IntArray(2)
            getLocationInWindow(location)
            val letter = (p.key.action as KeyAction.Text).text
            val variants = popupOptions(p.key)
            listener?.onLetterLongPress(
                letter,
                variants,
                location[0] + p.rect.centerX().toInt(),
                location[1] + p.rect.top.toInt(),
            )
            invalidate()
            return@Runnable
        }
        if (p.key.action == KeyAction.SwitchLanguage) {
            // مطوّلة زر اللغة: قائمة اللغات غير المفعّلة، ولا تبديل عند الرفع.
            longPressHandled = true
            if (temporaryLanguageOptions.isNotEmpty()) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                numberPopupKind = 4
                numberPopupAnchor = RectF(p.rect)
                numberPopupScrollY = 0f
                numberPopupScrolling = false
            }
            invalidate()
            return@Runnable
        }
        if (p.key.action == KeyAction.Shift) {
            // مطوّلة shift كابيتال ثابت، ولا نقرة قصيرة عند الرفع.
            longPressHandled = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener?.onShiftLongPress()
            invalidate()
            return@Runnable
        }
        val target = LongPressKeyTarget.fromKeyAction(p.key.action)
        if (target != null) {
            longPressHandled = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val behavior = KeyboardPreferences.longPressAction(target, preferences)
            if (target == LongPressKeyTarget.SPACE && behavior == KeyLongPressAction.OPEN_LANGUAGE_POPUP) {
                showEnabledLanguagesPopup(p.rect)
                invalidate()
                return@Runnable
            }
            activeLongPressUndo = KeyboardPreferences.undoDeletedTextOnLongPress(target, preferences)
            if (activeLongPressUndo || behavior != KeyLongPressAction.NONE) {
                activeLongPressAction = p.key.action
                activeLongPressBehavior = behavior
                listener?.onKeyLongPress(p.key.action, behavior)
            }
            val repeatInterval = KeyLongPressSettings.repeatIntervalMs(
                target,
                behavior,
                KeyboardPreferences.longPressSpeed(target, preferences),
                activeLongPressUndo,
            )
            if (repeatInterval != null) {
                repeatIntervalMs = repeatInterval
                repeating = true
                h.postDelayed(repeat, repeatIntervalMs)
            }
            invalidate()
            return@Runnable
        }
        if (p.key.popup.isEmpty()) return@Runnable
        popupItems = popupOptions(p.key)
        languagePopupIds = emptyList()
        if (popupItems.isEmpty()) return@Runnable
        popupIndex = 0
        val total = popupItems.size * popupItemW
        popupLeft = (p.rect.centerX() - total / 2).coerceIn(0f, (width - total).coerceAtLeast(0f))
        popupTop = p.rect.top - keyH - dp(6f)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private val repeat = object : Runnable {
        override fun run() {
            if (!repeating) return
            val action = pressed?.key?.action ?: return
            val target = LongPressKeyTarget.fromKeyAction(action) ?: return
            if (activeLongPressUndo) {
                activeLongPressBehavior?.let { listener?.onKeyLongPress(action, it) }
            } else if (target == LongPressKeyTarget.ENTER && activeLongPressBehavior == KeyLongPressAction.INSERT_BLANK_LINES) {
                listener?.onKeyLongPress(action, KeyLongPressAction.INSERT_BLANK_LINES)
            } else {
                listener?.onKey(KeyAction.Backspace)
            }
            if (repeating && pressed?.key?.action == action) {
                h.postDelayed(this, repeatIntervalMs)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val natural = (layout.rows.size * keyH + (layout.rows.size - 1).coerceAtLeast(0) * gap + pad * 2).toInt()
        setMeasuredDimension(w, natural)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { rects = emptyList() }

    private fun computeRects() {
        val out = ArrayList<KeyRect>()
        layout.rows.forEachIndexed { r, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            val avail = width - 2 * pad - gap * (row.size - 1)
            var x = pad
            row.forEachIndexed { c, k ->
                val w = avail * k.weight / total
                val top = pad + r * (keyH + gap)
                out += KeyRect(k, r, c, RectF(x, top, x + w, top + keyH))
                x += w + gap
            }
        }
        rects = out
    }

    // صف الأرقام العلوي بصيغته المحفوظة (إنجليزية افتراضياً).
    private val effectiveArabicDigitRow: Boolean
        get() = NumberKeyFunctions.effectiveArabicDigitRow(preferences.arabicDigitRow, secondSymbolsRow = false)

    /** رقم الصف الثاني في صفحة الرموز بصيغته المعكوسة، أو null لغيره. */
    private fun secondRowDigit(key: Key, rowIndex: Int): String? {
        if (rowIndex != 1 || !layout.id.startsWith("symbols")) return null
        val text = (key.action as? KeyAction.Text)?.text ?: return null
        val digit = NumberKeyFunctions.digitOf(text) ?: return null
        return NumberKeyFunctions.digitLabel(
            digit,
            NumberKeyFunctions.effectiveArabicDigitRow(preferences.arabicDigitRow, secondSymbolsRow = true),
        )
    }

    /** ما يكتبه المفتاح فعلاً: يطابق ما يظهر عليه. */
    private fun outputAction(kr: KeyRect): KeyAction =
        secondRowDigit(kr.key, kr.rowIndex)?.let { KeyAction.Text(it) } ?: kr.key.action

    private fun labelFor(k: Key, rowIndex: Int = -1): String {
        // صف الأرقام بصيغته الحالية: عربية ٠١٢٣٤ أو إنجليزية 01234.
        digitOfKey(k, rowIndex)?.let {
            return NumberKeyFunctions.digitLabel(it, effectiveArabicDigitRow)
        }
        secondRowDigit(k, rowIndex)?.let { return it }
        return when (k.action) {
        is KeyAction.Text -> when {
            layout.id == "ko" && shift != ShiftState.OFF -> KoreanHangulComposer.shiftedKey(k.label) ?: k.label
            shift != ShiftState.OFF && layout.id != "ar" && layout.id != "harakat" -> displayCase(k.label)
            else -> k.label
        }
        KeyAction.Enter -> enterLabel
        KeyAction.Space -> if (spaceSwitched && languageSwitchEnabled) {
            "‹ ${spaceSwipeTargetLabel ?: nextSpaceLabel} ›"
        } else "‹ $spaceLabel ›"
        KeyAction.Shift -> if (shift == ShiftState.CAPS) "⇪" else "⇧"
        else -> k.label
        }
    }

    private val designHints = mapOf(
        "ه" to "ة", "ي" to "ئ", "و" to "ؤ", "ا" to "آ", "أ" to "إ", "ل" to "لا", "ح" to "ء",
    )

    /** يرسم قطع التصميم ويعيد المفاتيح التي غطتها؛ الباقي يُرسم بالطريقة العادية. */
    private fun drawDesignArt(canvas: Canvas, art: KeyboardDesignArtSpec): Set<KeyRect> {
        val covered = HashSet<KeyRect>()
        rects.groupBy { it.rowIndex }.forEach { (rowIndex, row) ->
            val letterRow = rowIndex - 1
            if (layout.id == "ar" && letterRow in art.rows.indices && preferences.letterSymbolKeyBackgroundColor == null) {
                val letters = row.filter { !it.key.special }
                val groups = art.rows[letterRow]
                if (letters.size == groups.sumOf { it.size }) {
                    var start = 0
                    groups.forEachIndexed { index, group ->
                        val keys = letters.subList(start, start + group.size)
                        start += group.size
                        val bounds = RectF(keys.first().rect.left, keys.first().rect.top, keys.last().rect.right, keys.last().rect.bottom)
                        if (KeyboardDesignArt.drawGroup(context, canvas, art, letterRow, index, bounds)) covered.addAll(keys)
                    }
                }
            }
            row.forEach { kr ->
                val name = designPieceName(kr)
                if (name != null && KeyboardDesignArt.drawPlain(context, canvas, art, name, kr.rect)) covered.add(kr)
            }
        }
        return covered
    }

    private fun designPieceName(kr: KeyRect): String? {
        if (kr.rowIndex == 0) return "number".takeIf { preferences.numberKeyBackgroundColor == null }
        val bottom = kr.rowIndex == layout.rows.lastIndex
        if (preferences.bottomButtonBackgroundColor != null) return null
        if (kr.key.action == KeyAction.Backspace) return "backspace"
        if (!bottom) return null
        return when (kr.key.action) {
            KeyAction.SwitchSymbols, KeyAction.SwitchLetters -> "symbols"
            KeyAction.SwitchLanguage -> "language"
            KeyAction.Space -> "space"
            KeyAction.SwitchHarakat -> "harakat"
            KeyAction.Enter -> "enter"
            else -> "comma"
        }
    }

    override fun onDraw(canvas: Canvas) {
        // منطقة الإبطال: عند ضغط مفتاح أو رفعه تُبطل حدوده وحده،
        // فلا تُرسم الزخرفة والمفاتيح خارجها في ذلك الإطار.
        val clip = canvas.clipBounds
        val colors = KeyboardThemes.resolve(context, preferences.theme)
        val designTheme = KeyboardDesignThemes.byId(preferences.theme)
        val appearance = KeyboardAppearanceColors.resolve(colors, preferences)
        val wallpaper = backgroundWallpaper
        // التصاميم ذات الرسوم: خلفيتها ترسمها اللوحة الأم خلف الشريطين والمفاتيح معاً.
        val art = KeyboardDesignArt.byId(preferences.theme)
            ?.takeIf { wallpaper == null && backgroundColor == null }
        if (art != null) {
            // لا شيء هنا.
        } else if (wallpaper != null) {
            wallpaper.setBounds(0, 0, width, height)
            wallpaper.draw(canvas)
        } else if (backgroundColor == null && colors.backgroundEnd != null) {
            val gradientKey = (width.toLong() shl 42) or (height.toLong() shl 21) or
                (colors.background.toLong() and 0x1FFFFF)
            if (cachedGradient == null || cachedGradientKey != gradientKey) {
                cachedGradientKey = gradientKey
                cachedGradient = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    colors.background, colors.backgroundEnd, Shader.TileMode.CLAMP,
                )
            }
            backgroundPaint.shader = cachedGradient
            backgroundPaint.style = Paint.Style.FILL
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)
            backgroundPaint.shader = null
            if (designTheme != null) {
                KeyboardDesignThemes.drawMotif(
                    canvas = canvas,
                    width = width,
                    height = height,
                    clip = clip,
                    motif = designTheme.motif,
                    baseColor = designTheme.motifColor,
                    path = ornamentPath,
                    paint = backgroundPaint,
                    dp = ::dp,
                )
            } else {
                // Decorated Yemeni background (the default): calm diagonal
                // gradient with a faint Yemeni geometric ornament — a diamond
                // lattice with a small diamond at each crossing — drawn behind
                // the keys at very low alpha so letters stay perfectly clear.
                backgroundPaint.style = Paint.Style.STROKE
                backgroundPaint.strokeWidth = dp(1f)
                backgroundPaint.color = Color.argb(30, Color.red(colors.accent), Color.green(colors.accent), Color.blue(colors.accent))
                val step = dp(38f)
                val half = step / 2f
                var row = 0
                var cy = -half
                while (cy < height + half) {
                    var cx = if (row % 2 == 0) -half else 0f
                    while (cx < width + half) {
                        if (cx + half < clip.left || cx - half > clip.right ||
                            cy + half < clip.top || cy - half > clip.bottom
                        ) { cx += step; continue }
                        // Outer diamond of the lattice.
                        ornamentPath.reset()
                        ornamentPath.moveTo(cx, cy - half)
                        ornamentPath.lineTo(cx + half, cy)
                        ornamentPath.lineTo(cx, cy + half)
                        ornamentPath.lineTo(cx - half, cy)
                        ornamentPath.close()
                        canvas.drawPath(ornamentPath, backgroundPaint)
                        // Small inner diamond at the crossing.
                        val inner = half * 0.34f
                        ornamentPath.reset()
                        ornamentPath.moveTo(cx, cy - inner)
                        ornamentPath.lineTo(cx + inner, cy)
                        ornamentPath.lineTo(cx, cy + inner)
                        ornamentPath.lineTo(cx - inner, cy)
                        ornamentPath.close()
                        canvas.drawPath(ornamentPath, backgroundPaint)
                        cx += step
                    }
                    cy += half
                    row++
                }
                backgroundPaint.style = Paint.Style.FILL
            }
        } else {
            canvas.drawColor(backgroundColor ?: colors.background)
        }
        if (rects.isEmpty() && width > 0) computeRects()
        val radius = dp(8f)
        val allSurfaceColor = preferences.keyboardBackgroundColor?.takeIf {
            preferences.keyboardBackgroundImageAllSurfaces && preferences.keyboardBackgroundImagePath.isBlank()
        }

        val strokeWidthPx = dp(1.2f)
        val artKeys = if (art != null) drawDesignArt(canvas, art) else emptySet()
        for (kr in rects) {
            if (kr.rect.right < clip.left || kr.rect.left > clip.right ||
                kr.rect.bottom < clip.top || kr.rect.top > clip.bottom
            ) continue
            val isBottomStyled = appearance.keyUsesBottomColors(kr.key.action) || kr.rowIndex == layout.rows.lastIndex
            val isNumberStyled = kr.rowIndex == 0
            val isActiveState = kr === pressed ||
                (kr.key.action == KeyAction.Shift && shift != ShiftState.OFF) ||
                (kr.key.action == KeyAction.SwitchLanguage && temporaryLanguageActive)
            val isDesignLetterKey = designTheme != null &&
                !isActiveState &&
                allSurfaceColor == null &&
                !isBottomStyled &&
                !isNumberStyled &&
                !kr.key.special &&
                kr.key.action != KeyAction.ToggleSymbolShift
            val fillColor = when {
                kr === pressed -> colors.accent
                kr.key.action == KeyAction.Shift && shift != ShiftState.OFF -> colors.accent
                // اللغة المؤقتة تعمل: زر اللغة ممتلئ متشبع اللون حتى النقر عليه.
                kr.key.action == KeyAction.SwitchLanguage && temporaryLanguageActive -> colors.accent
                allSurfaceColor != null -> allSurfaceColor
                isDesignLetterKey -> designTheme!!.letterKeyColor(kr.rowIndex, kr.colIndex)
                designTheme != null && (isNumberStyled || isBottomStyled) -> designTheme.numberKeyColor
                kr.key.action == KeyAction.ToggleSymbolShift && layout.id.endsWith("-shifted") ->
                    appearance.keyBackground(kr.rowIndex, layout.rows.lastIndex, kr.key)
                appearance.keyUsesBottomColors(kr.key.action) ->
                    appearance.keyBackground(kr.rowIndex, layout.rows.lastIndex, kr.key)
                kr.rowIndex == 0 -> appearance.keyBackground(kr.rowIndex, layout.rows.lastIndex, kr.key)
                kr.rowIndex == layout.rows.lastIndex -> appearance.keyBackground(kr.rowIndex, layout.rows.lastIndex, kr.key)
                kr.key.special -> colors.special
                else -> appearance.keyBackground(kr.rowIndex, layout.rows.lastIndex, kr.key)
            }
            keyPaint.style = Paint.Style.FILL
            keyPaint.color = if (photoBackgroundVisible) {
                val alpha = when {
                    kr === pressed -> 238
                    preferences.keyboardBackgroundImageAllSurfaces -> if (kr.key.special) 154 else 138
                    kr.key.special -> 238
                    else -> 218
                }
                KeyboardAppearancePreferences.overImage(fillColor, alpha)
            } else fillColor
            val hasArt = art != null && kr in artKeys
            if (hasArt) {
                if (kr === pressed || isActiveState) {
                    keyPaint.color = Color.argb(96, 0, 0, 0)
                    canvas.drawRoundRect(kr.rect, radius, radius, keyPaint)
                }
            } else if (designTheme != null && !photoBackgroundVisible) {
                val shape = if (isBottomStyled || kr.key.action == KeyAction.Space) {
                    KeyboardKeyShape.ROUNDED
                } else {
                    designTheme.keyShape
                }
                val letterSlot = !isBottomStyled && !isNumberStyled && !kr.key.special &&
                    kr.key.action != KeyAction.ToggleSymbolShift
                val corner = dp(if (letterSlot) designTheme.letterRadiusDp else designTheme.controlRadiusDp)
                KeyboardDesignThemes.buildKeyPath(kr.rect, shape, corner, ornamentPath)
                canvas.drawPath(ornamentPath, keyPaint)
                (if (letterSlot) designTheme.letterStrokeColor else designTheme.keyStrokeColor)?.let { stroke ->
                    keyPaint.style = Paint.Style.STROKE
                    keyPaint.strokeWidth = strokeWidthPx
                    keyPaint.color = stroke
                    canvas.drawPath(ornamentPath, keyPaint)
                    keyPaint.style = Paint.Style.FILL
                }
            } else {
                canvas.drawRoundRect(kr.rect, radius, radius, keyPaint)
            }
            val glyphColor = when {
                hasArt && isDesignLetterKey -> preferences.letterSymbolGlyphColor ?: art!!.letterColor
                hasArt && isNumberStyled -> preferences.numberKeyGlyphColor ?: art!!.plainTextColor
                hasArt && !isActiveState -> preferences.bottomButtonGlyphColor ?: art!!.plainTextColor
                isActiveState && designTheme != null -> Color.WHITE
                isDesignLetterKey -> designTheme!!.letterTextColor
                designTheme != null && (isNumberStyled || isBottomStyled || kr.key.special) -> designTheme.numberTextColor
                else -> appearance.keyGlyph(kr.rowIndex, layout.rows.lastIndex, kr.key)
            }
            if (kr.key.action == KeyAction.Shift || kr.key.action == KeyAction.ToggleSymbolShift) {
                drawShiftGlyph(
                    canvas,
                    kr.rect,
                    glyphColor,
                    kr.key.action == KeyAction.Shift && shift == ShiftState.CAPS,
                )
                continue
            }
            val label = labelFor(kr.key, kr.rowIndex)
            textPaint.color = glyphColor
            val diacriticLabel = isHarakatLabel(label)
            val fontSize = when {
                diacriticLabel -> (preferences.fontSize * 1.45f).coerceAtLeast(27f)
                kr.key.action == KeyAction.Space -> preferences.fontSize * 0.70f
                label.length > 1 -> preferences.fontSize * 0.78f
                else -> preferences.fontSize.toFloat()
            }
            textPaint.textSize = dp(fontSize)
            // الخط المختار يشمل الحروف وزر المسافة ولغته والأرقام والرموز.
            textPaint.typeface = KeyboardFonts.typefaceForText(context, label, layout.id, preferences)
            if (!diacriticLabel && label.length > 1) {
                val availableWidth = (kr.rect.width() - dp(10f)).coerceAtLeast(dp(1f))
                textPaint.textSize = fittedKeyboardLabelTextSize(
                    baseSize = textPaint.textSize,
                    measuredWidth = textPaint.measureText(label),
                    availableWidth = availableWidth,
                )
            }
            val fm = reusableFontMetrics.also { textPaint.getFontMetrics(it) }
            if (diacriticLabel) drawMarkLabel(canvas, label, kr.rect.centerX(), kr.rect.centerY(), fontSize, kr.rect)
            else if (kr.key.action == KeyAction.ToggleSymbolPage && layout.id == "ja" && label.endsWith("…")) {
                drawJapanesePageToggleLabel(canvas, kr.rect, label)
            } else {
                val lightLetter = hasArt && isDesignLetterKey && glyphColor == Color.WHITE
                if (lightLetter) textPaint.setShadowLayer(dp(1.5f), 0f, dp(1f), Color.argb(90, 0, 0, 0))
                canvas.drawText(label, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2, textPaint)
                if (lightLetter) textPaint.clearShadowLayer()
                // الإشارة الصغيرة فوق الحرف كما في رسم التصميم.
                val hint = designHints[label]?.takeIf { hasArt && isDesignLetterKey && it in kr.key.popup }
                if (hint != null) {
                    textPaint.textSize = dp(fontSize * 0.40f)
                    textPaint.alpha = 210
                    canvas.drawText(hint, kr.rect.centerX() + kr.rect.width() * 0.22f, kr.rect.top + kr.rect.height() * 0.22f, textPaint)
                    textPaint.alpha = 255
                }
            }
            // علامة وظيفة الرقم صغيرة في زاويته العليا، رسم خفيف بلا حساب ثقيل.
            digitOfKey(kr.key, kr.rowIndex)?.let { digit ->
                NumberKeyFunctions.functionFor(digit)?.let { function ->
                    textPaint.textSize = dp(9f)
                    textPaint.typeface = KeyboardFonts.latinTypeface(context, preferences)
                    textPaint.color = glyphColor
                    textPaint.alpha = 170
                    canvas.drawText(
                        when (digit) {
                            0 -> NumberKeyFunctions.digitRowCornerGlyph(effectiveArabicDigitRow)
                            1 -> oneCornerGlyph
                            else -> function.cornerGlyph
                        },
                        kr.rect.right - dp(9f),
                        kr.rect.top + dp(11f),
                        textPaint,
                    )
                    textPaint.alpha = 255
                }
            }
        }

        if (popupItems.isNotEmpty()) {
            val total = popupItems.size * popupItemW
            val languagePopup = languagePopupIds.isNotEmpty()
            val itemHeight = if (languagePopup) popupItemH else keyH
            if (!languagePopup) {
                keyPaint.color = colors.special
                canvas.drawRoundRect(popupLeft, popupTop, popupLeft + total, popupTop + itemHeight, radius, radius, keyPaint)
            }
            popupItems.forEachIndexed { i, s ->
                val l = popupLeft + i * popupItemW
                if (languagePopup) {
                    keyPaint.color = if (i == popupIndex) colors.accent else colors.special
                    val inset = dp(1.5f)
                    canvas.drawRoundRect(
                        l + inset, popupTop + inset, l + popupItemW - inset, popupTop + itemHeight - inset,
                        dp(7f), dp(7f), keyPaint,
                    )
                } else if (i == popupIndex) {
                    keyPaint.color = colors.accent
                    canvas.drawRoundRect(l + 2, popupTop + 2, l + popupItemW - 2, popupTop + itemHeight - 2, radius, radius, keyPaint)
                }
                textPaint.color = colors.text
                textPaint.typeface = KeyboardFonts.typefaceForText(context, s, layout.id, preferences)
                val preferredSize = if (languagePopup) dp((preferences.fontSize * 0.62f).coerceIn(10f, 13f))
                    else dp(preferences.fontSize.toFloat())
                textPaint.textSize = if (languagePopup) fittedKeyboardLabelTextSize(
                    preferredSize,
                    textPaint.apply { textSize = preferredSize }.measureText(s),
                    (popupItemW - dp(8f)).coerceAtLeast(dp(4f)),
                ) else preferredSize
                val fm = textPaint.fontMetrics
                canvas.drawText(s, l + popupItemW / 2, popupTop + itemHeight / 2 - (fm.ascent + fm.descent) / 2, textPaint)
            }
        }

        if (pinyinTonePopupItems.isNotEmpty()) {
            val total = pinyinTonePopupItems.size * popupItemW
            keyPaint.color = colors.special
            canvas.drawRoundRect(popupLeft, popupTop, popupLeft + total, popupTop + keyH, radius, radius, keyPaint)
            pinyinTonePopupItems.forEachIndexed { index, text ->
                val left = popupLeft + index * popupItemW
                if (index == pinyinTonePressedIndex) {
                    keyPaint.color = colors.accent
                    canvas.drawRoundRect(left + 2, popupTop + 2, left + popupItemW - 2, popupTop + keyH - 2, radius, radius, keyPaint)
                }
                textPaint.color = colors.text
                textPaint.typeface = KeyboardFonts.latinTypeface(context, preferences)
                textPaint.textSize = dp(preferences.fontSize.toFloat())
                val fm = textPaint.fontMetrics
                canvas.drawText(text, left + popupItemW / 2, popupTop + keyH / 2 - (fm.ascent + fm.descent) / 2, textPaint)
            }
        }

        if (harakatPopupVisible) {
            keyPaint.style = Paint.Style.FILL
            keyPaint.shader = null
            keyPaint.color = Color.argb(105, 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), keyPaint)
        }
        harakatPalette()?.let { palette ->
            keyPaint.style = Paint.Style.FILL
            keyPaint.shader = null
            keyPaint.color = Color.rgb(23, 34, 53)
            canvas.drawRoundRect(palette.bounds, dp(20f), dp(20f), keyPaint)
            keyPaint.style = Paint.Style.STROKE
            keyPaint.strokeWidth = dp(1.5f)
            keyPaint.color = Color.rgb(65, 84, 114)
            val outer = RectF(palette.bounds).apply { inset(keyPaint.strokeWidth / 2, keyPaint.strokeWidth / 2) }
            canvas.drawRoundRect(outer, dp(20f), dp(20f), keyPaint)
            keyPaint.style = Paint.Style.FILL
            palette.cells.forEachIndexed { index, cell ->
                val colorsForRow = when (cell.row) {
                    0 -> intArrayOf(Color.rgb(36, 111, 188), Color.rgb(16, 68, 124), Color.rgb(57, 165, 255))
                    1 -> intArrayOf(Color.rgb(0, 153, 106), Color.rgb(0, 94, 67), Color.rgb(20, 215, 158))
                    else -> intArrayOf(Color.rgb(126, 55, 177), Color.rgb(75, 31, 121), Color.rgb(184, 91, 255))
                }
                val isPressed = index == pressedHarakatIndex
                keyPaint.shader = if (isPressed) null else LinearGradient(
                    cell.bounds.left, cell.bounds.top, cell.bounds.left, cell.bounds.bottom,
                    colorsForRow[0], colorsForRow[1], Shader.TileMode.CLAMP,
                )
                keyPaint.color = if (isPressed) colors.accent else colorsForRow[0]
                canvas.drawRoundRect(cell.bounds, dp(16f), dp(16f), keyPaint)
                keyPaint.shader = null
                keyPaint.style = Paint.Style.STROKE
                keyPaint.strokeWidth = dp(1.25f)
                keyPaint.color = if (isPressed) colors.text else colorsForRow[2]
                val border = RectF(cell.bounds).apply { inset(keyPaint.strokeWidth / 2, keyPaint.strokeWidth / 2) }
                canvas.drawRoundRect(border, dp(16f), dp(16f), keyPaint)
                keyPaint.style = Paint.Style.FILL
                textPaint.color = Color.WHITE
                textPaint.typeface = KeyboardFonts.arabicTypeface(context, preferences)
                drawMarkLabel(canvas, cell.mark, cell.bounds.centerX(), cell.bounds.centerY(), (preferences.fontSize * 1.6f).coerceAtLeast(30f), cell.bounds)
            }
        }
        numberPalette()?.let { palette ->
            keyPaint.style = Paint.Style.FILL
            keyPaint.shader = null
            keyPaint.color = Color.argb(105, 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), keyPaint)
            keyPaint.color = Color.rgb(23, 34, 53)
            canvas.drawRoundRect(palette.bounds, dp(20f), dp(20f), keyPaint)
            keyPaint.style = Paint.Style.STROKE
            keyPaint.strokeWidth = dp(1.5f)
            keyPaint.color = Color.rgb(65, 84, 114)
            val outer = RectF(palette.bounds).apply { inset(keyPaint.strokeWidth / 2, keyPaint.strokeWidth / 2) }
            canvas.drawRoundRect(outer, dp(20f), dp(20f), keyPaint)
            keyPaint.style = Paint.Style.FILL
            val currentId = when (numberPopupKind) {
                1 -> currentBackgroundId
                3 -> currentFontId
                4 -> "" // لا اختيار حالي في اللغات المؤقتة
                else -> currentLanguageCode
            }
            // قصّ داخل حدود القائمة: الخلية الممرّرة جزئياً لا ترسم خارجها.
            val clipSave = canvas.save()
            canvas.clipRect(palette.bounds)
            palette.cells.forEachIndexed { index, cell ->
                val selected = cell.id == currentId
                val isPressed = index == pressedNumberPopupIndex
                keyPaint.color = when {
                    isPressed || selected -> colors.accent
                    numberPopupKind == 1 -> KeyboardThemes.resolve(context, cell.id).background
                    else -> Color.rgb(36, 54, 84)
                }
                canvas.drawRoundRect(cell.bounds, dp(16f), dp(16f), keyPaint)
                textPaint.color = if (numberPopupKind == 1 && !selected && !isPressed) {
                    KeyboardThemes.resolve(context, cell.id).text
                } else Color.WHITE
                if (numberPopupKind == 3) {
                    // كل خط باسمه وعينته في خطه نفسه كما في الإعدادات:
                    // العربية «ألف با تا» واللاتينية «ABC».
                    val option = (KeyboardFonts.arabicOptions + KeyboardFonts.latinOptions)
                        .firstOrNull { it.id == cell.id }
                    textPaint.typeface = option?.let {
                        KeyboardFonts.previewTypeface(context, it, preferences.fontWeight)
                    } ?: KeyboardFonts.arabicTypeface(context, preferences)
                    val sample = if (option in KeyboardFonts.arabicOptions) "ألف با تا" else "ABC"
                    val nameSize = dp(12f)
                    textPaint.textSize = fittedKeyboardLabelTextSize(
                        nameSize,
                        textPaint.apply { textSize = nameSize }.measureText(cell.label),
                        (cell.bounds.width() - dp(10f)).coerceAtLeast(dp(4f)),
                    )
                    var fm = textPaint.fontMetrics
                    canvas.drawText(
                        cell.label, cell.bounds.centerX(),
                        cell.bounds.top + dp(19f) - (fm.ascent + fm.descent) / 2, textPaint,
                    )
                    val sampleSize = dp(14f)
                    textPaint.textSize = fittedKeyboardLabelTextSize(
                        sampleSize,
                        textPaint.apply { textSize = sampleSize }.measureText(sample),
                        (cell.bounds.width() - dp(10f)).coerceAtLeast(dp(4f)),
                    )
                    fm = textPaint.fontMetrics
                    canvas.drawText(
                        sample, cell.bounds.centerX(),
                        cell.bounds.bottom - dp(15f) - (fm.ascent + fm.descent) / 2, textPaint,
                    )
                } else {
                    textPaint.typeface = KeyboardFonts.arabicTypeface(context, preferences)
                    val preferredSize = dp(11f)
                    textPaint.textSize = fittedKeyboardLabelTextSize(
                        preferredSize,
                        textPaint.apply { textSize = preferredSize }.measureText(cell.label),
                        (cell.bounds.width() - dp(8f)).coerceAtLeast(dp(4f)),
                    )
                    val fm = textPaint.fontMetrics
                    canvas.drawText(
                        cell.label,
                        cell.bounds.centerX(),
                        cell.bounds.centerY() - (fm.ascent + fm.descent) / 2,
                        textPaint,
                    )
                }
            }
            canvas.restoreToCount(clipSave)
            if (palette.maxScrollY > 0f) {
                // مؤشر تمرير صغير يدل أن في القائمة مزيداً للأسفل.
                val trackH = palette.bounds.height() - dp(16f)
                val thumbH = (trackH * palette.bounds.height() /
                    (palette.bounds.height() + palette.maxScrollY)).coerceAtLeast(dp(24f))
                val thumbTop = palette.bounds.top + dp(8f) +
                    (trackH - thumbH) * (numberPopupScrollY / palette.maxScrollY)
                keyPaint.color = Color.argb(150, 255, 255, 255)
                canvas.drawRoundRect(
                    palette.bounds.right - dp(6f), thumbTop,
                    palette.bounds.right - dp(3f), thumbTop + thumbH, dp(2f), dp(2f), keyPaint,
                )
            }
        }
        afterNextDraw?.let { callback ->
            afterNextDraw = null
            post { callback() }
        }
    }

    private fun isHarakatLabel(text: String): Boolean = text.isNotEmpty() && text.all {
        it in '\u064B'..'\u0658' || it == '\u0670'
    }

    private fun drawMarkLabel(canvas: Canvas, mark: String, centerX: Float, centerY: Float, size: Float, bounds: RectF? = null) {
        // مواضع التشكيل ثابتة من حدود الخلية لا من الخط: كل حركة في
        // وسط مفتاحها، والضمة/الفتحة فوق الشدة مباشرة والمجموعة في
        // الوسط، والكسرة أسفل الوسط قليلاً وتحت الشدة معها. التمركز
        // والتكبير بحبر العلامة الفعلي في drawCenteredMark، فمهما
        // تغير الخط بقيت المواضع كما هي.
        val cellHeight = bounds?.height() ?: dp(size)
        val upperMark = when (mark) {
            "\u0651\u064E" -> "\u064E"
            "\u0651\u064F" -> "\u064F"
            "\u0651\u064B" -> "\u064B"
            "\u0651\u064C" -> "\u064C"
            else -> null
        }
        val lowerMark = when (mark) {
            "\u0651\u0650" -> "\u0650"
            "\u0651\u064D" -> "\u064D"
            else -> null
        }
        textPaint.textSize = dp(if (upperMark == null && lowerMark == null) size else size * 0.70f)
        when {
            upperMark != null -> {
                drawCenteredMark(canvas, upperMark, centerX, centerY - cellHeight * 0.20f, bounds, targetFraction = 0.34f)
                drawCenteredMark(canvas, "\u0651", centerX, centerY + cellHeight * 0.20f, bounds, targetFraction = 0.34f)
            }
            lowerMark != null -> {
                drawCenteredMark(canvas, "\u0651", centerX, centerY - cellHeight * 0.20f, bounds, targetFraction = 0.34f)
                drawCenteredMark(canvas, lowerMark, centerX, centerY + cellHeight * 0.20f, bounds, targetFraction = 0.34f)
            }
            mark == "\u0650" || mark == "\u064D" ->
                drawCenteredMark(canvas, mark, centerX, centerY + cellHeight * 0.14f, bounds)
            else -> drawCenteredMark(canvas, mark, centerX, centerY, bounds)
        }
    }

    private fun drawJapanesePageToggleLabel(canvas: Canvas, bounds: RectF, label: String) {
        val originalAlign = textPaint.textAlign
        val kana = label.removeSuffix("…")
        val labelSize = dp(preferences.fontSize * 0.76f)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = labelSize
        val kanaWidth = textPaint.measureText(kana)
        val baseline = bounds.centerY() - (textPaint.fontMetrics.ascent + textPaint.fontMetrics.descent) / 2
        textPaint.textSize = labelSize * 0.62f
        val ellipsisWidth = textPaint.measureText("…")
        val availableWidth = (bounds.width() - dp(14f)).coerceAtLeast(dp(1f))
        val scale = minOf(1f, availableWidth / (kanaWidth + ellipsisWidth))
        val x = bounds.left + dp(7f)
        textPaint.textSize = labelSize * scale
        canvas.drawText(kana, x, baseline, textPaint)
        textPaint.textSize = labelSize * 0.62f * scale
        canvas.drawText("…", x + kanaWidth * scale, baseline, textPaint)
        textPaint.textAlign = originalAlign
    }

    private fun drawCenteredMark(
        canvas: Canvas,
        mark: String,
        centerX: Float,
        centerY: Float,
        bounds: RectF? = null,
        targetFraction: Float = 0.58f,
    ) {
        // علامة التشكيل المجرّدة عرض تقدّمها صفر وحبرها مزاح عن نقطة
        // الرسم بحسب الخط، فتمركزها بمقاييس الخط يجعلها صغيرة في
        // طرف المفتاح. التمركز والتكبير هنا بحبرها الفعلي: تُقاس
        // حدود الحبر، وتُكبَّر حتى تملأ نسبتها من الخلية، ثم يُرسم
        // وسط حبرها في وسط الخلية تماماً.
        val inkBounds = Rect()
        textPaint.getTextBounds(mark, 0, mark.length, inkBounds)
        if (bounds != null && isHarakatLabel(mark) && inkBounds.width() > 0 && inkBounds.height() > 0) {
            val targetHeight = bounds.height() * targetFraction
            val targetWidth = bounds.width() * 0.62f
            val scale = minOf(targetHeight / inkBounds.height(), targetWidth / inkBounds.width())
                .coerceIn(0.5f, 4f)
            if (scale != 1f) {
                textPaint.textSize *= scale
                textPaint.getTextBounds(mark, 0, mark.length, inkBounds)
            }
        }
        val originalAlign = textPaint.textAlign
        textPaint.textAlign = Paint.Align.LEFT
        val x = centerX - inkBounds.left - inkBounds.width() / 2f
        var baseline = centerY - inkBounds.top - inkBounds.height() / 2f
        if (bounds != null) {
            val inset = dp(2f)
            val minimumBaseline = bounds.top + inset - inkBounds.top
            val maximumBaseline = bounds.bottom - inset - inkBounds.bottom
            if (minimumBaseline <= maximumBaseline) {
                baseline = baseline.coerceIn(minimumBaseline, maximumBaseline)
            }
        }
        canvas.drawText(mark, x, baseline, textPaint)
        textPaint.textAlign = originalAlign
    }

    private fun drawShiftGlyph(canvas: Canvas, rect: RectF, color: Int, caps: Boolean) {
        val glyphWidth = minOf(dp(27f), rect.width() * 0.62f)
        val glyphHeight = minOf(dp(23f), rect.height() * 0.58f)
        val left = rect.centerX() - glyphWidth / 2f
        val top = rect.centerY() - glyphHeight / 2f
        val right = left + glyphWidth
        val center = rect.centerX()
        val path = Path().apply {
            moveTo(center, top)
            lineTo(left, top + glyphHeight * 0.42f)
            lineTo(left + glyphWidth * 0.28f, top + glyphHeight * 0.42f)
            lineTo(left + glyphWidth * 0.28f, top + glyphHeight * 0.74f)
            lineTo(right - glyphWidth * 0.28f, top + glyphHeight * 0.74f)
            lineTo(right - glyphWidth * 0.28f, top + glyphHeight * 0.42f)
            lineTo(right, top + glyphHeight * 0.42f)
            close()
        }
        keyPaint.style = Paint.Style.FILL
        keyPaint.shader = null
        keyPaint.color = color
        canvas.drawPath(path, keyPaint)
        val barTop = top + glyphHeight * 0.83f
        val barBottom = top + glyphHeight * 0.94f
        canvas.drawRoundRect(left + glyphWidth * 0.08f, barTop, right - glyphWidth * 0.08f, barBottom, dp(2f), dp(2f), keyPaint)
        if (caps) {
            val secondTop = top + glyphHeight * 1.01f
            canvas.drawRoundRect(left + glyphWidth * 0.08f, secondTop, right - glyphWidth * 0.08f, secondTop + dp(2f), dp(1f), dp(1f), keyPaint)
        }
    }

    /** رقم صف الأرقام الأعلى فقط؛ وظائفه في NumberKeyFunctions. */
    private fun digitOfKey(key: Key, rowIndex: Int): Int? {
        if (rowIndex != 0) return null
        val text = (key.action as? KeyAction.Text)?.text ?: return null
        return NumberKeyFunctions.digitOf(text)
    }

    private data class NumberCell(val id: String, val label: String, val bounds: RectF)
    private data class NumberPalette(
        val bounds: RectF,
        val cells: List<NumberCell>,
        val maxScrollY: Float,
    ) {
        fun itemAt(x: Float, y: Float): Int? {
            if (!bounds.contains(x, y)) return null
            val index = cells.indexOfFirst { it.bounds.contains(x, y) }
            return index.takeIf { it >= 0 }
        }
    }

    /**
     * قائمة منسدلة للأسفل تحت صف الأرقام، بأحجام قائمة التشكيل نفسها،
     * داخل حدود اللوحة دائماً: ما زاد عن الارتفاع المتاح تحت الأرقام
     * يُمرَّر بالسحب (NumberPopupScroll)، والخلايا المرئية فقط تُرسم.
     */
    private fun numberPalette(): NumberPalette? {
        if (numberPopupKind == 0 || width <= 0) return null
        val options = when (numberPopupKind) {
            1 -> backgroundOptions
            3 -> fontOptions
            4 -> temporaryLanguageOptions
            else -> languageOptions
        }
        if (options.isEmpty()) return null
        val columns = if (numberPopupKind == 3) 2 else 4
        val rows = (options.size + columns - 1) / columns
        val padding = dp(8f)
        val gap = dp(6f)
        val available = (width - 2 * pad - 2 * padding - (columns - 1) * gap).coerceAtLeast(dp(36f) * columns)
        val cellWidth = minOf(if (numberPopupKind == 3) dp(150f) else dp(76f), available / columns)
        val cellHeight = if (numberPopupKind == 3) dp(52f) else dp(44f)
        val innerWidth = columns * cellWidth + (columns - 1) * gap
        val paletteWidth = padding * 2 + innerWidth
        val contentHeight = padding * 2 + rows * cellHeight + (rows - 1) * gap
        val anchor = numberPopupAnchor
        val centerX = anchor?.centerX() ?: width / 2f
        val left = (centerX - paletteWidth / 2).coerceIn(0f, (width - paletteWidth).coerceAtLeast(0f))
        // قوائم الأرقام للأسفل لأن الأرقام في الأعلى؛ قائمة زر اللغة
        // في الأسفل فتصعد للأعلى فوق الحروف، وكلها داخل حدود اللوحة.
        val upward = numberPopupKind == 4
        val desiredTop = if (upward) (anchor?.top ?: height.toFloat()) - contentHeight - dp(6f)
            else (anchor?.bottom ?: 0f) + dp(6f)
        val availableHeight = (if (upward) (anchor?.top ?: height.toFloat()) - dp(6f)
            else height - desiredTop - dp(6f)).coerceAtLeast(cellHeight + padding * 2)
        val visibleHeight = NumberPopupScroll.visibleHeight(contentHeight, availableHeight)
        val maxScroll = NumberPopupScroll.maxScroll(contentHeight, availableHeight)
        val scroll = NumberPopupScroll.clampScroll(numberPopupScrollY, contentHeight, availableHeight)
        val top = (if (upward) (anchor?.top ?: height.toFloat()) - visibleHeight - dp(6f)
            else desiredTop).coerceIn(0f, (height - visibleHeight).coerceAtLeast(0f))
        val bounds = RectF(left, top, left + paletteWidth, top + visibleHeight)
        val cells = options.mapIndexedNotNull { index, (id, label) ->
            val row = index / columns
            val col = index % columns
            val cellLeft = left + padding + col * (cellWidth + gap)
            val cellTop = top + padding + row * (cellHeight + gap) - scroll
            val cellBounds = RectF(cellLeft, cellTop, cellLeft + cellWidth, cellTop + cellHeight)
            // المرئية فقط، ولو جزئياً، حتى لا يثقل الرسم بكثرة اللغات.
            if (cellBounds.bottom <= bounds.top || cellBounds.top >= bounds.bottom) null
            else NumberCell(id, label, cellBounds)
        }
        return NumberPalette(bounds, cells, maxScroll)
    }

    private fun harakatPalette(): HarakatPalette? {
        if (!harakatPopupVisible || width <= 0 || rects.isEmpty()) return null
        val columns = 5
        val isJapanese = layout.id == "ja"
        val rows = if (isJapanese) KeyboardLayouts.japaneseSmallKanaRows else KeyboardLayouts.harakatRows
        val padding = dp(8f)
        val gap = dp(6f)
        val available = (width - 2 * pad - 2 * padding - (columns - 1) * gap).coerceAtLeast(dp(36f) * columns)
        val cellWidth = minOf(dp(52f), available / columns)
        val cellHeight = dp(44f)
        val innerWidth = columns * cellWidth + (columns - 1) * gap
        val paletteWidth = padding * 2 + innerWidth
        val paletteHeight = padding * 2 + rows.size * cellHeight + (rows.size - 1) * gap
        val anchor = rects.firstOrNull { it.key.action == KeyAction.SwitchHarakat }?.rect
            ?: rects.firstOrNull { it.key.action == KeyAction.Space }?.rect
        val centerX = anchor?.centerX() ?: width / 2f
        val left = (centerX - paletteWidth / 2).coerceIn(0f, (width - paletteWidth).coerceAtLeast(0f))
        val desiredTop = (anchor?.top ?: height.toFloat()) - paletteHeight - dp(6f)
        val top = desiredTop.coerceIn(0f, (height - paletteHeight).coerceAtLeast(0f))
        val paletteBounds = RectF(left, top, left + paletteWidth, top + paletteHeight)
        val cells = buildList {
            rows.forEachIndexed { rowIndex, marks ->
                val groupWidth = marks.size * cellWidth + (marks.size - 1) * gap
                val groupLeft = left + padding + (innerWidth - groupWidth) / 2
                val cellTop = top + padding + rowIndex * (cellHeight + gap)
                marks.forEachIndexed { markIndex, mark ->
                    val colFromLeft = if (isJapanese) markIndex else marks.lastIndex - markIndex
                    val cellLeft = groupLeft + colFromLeft * (cellWidth + gap)
                    add(HarakatCell(mark, rowIndex, RectF(cellLeft, cellTop, cellLeft + cellWidth, cellTop + cellHeight)))
                }
            }
        }
        return HarakatPalette(paletteBounds, cells)
    }

    internal fun harakatCellCenterForTesting(rowIndex: Int, markIndex: Int): Pair<Float, Float>? {
        if (rects.isEmpty() && width > 0) computeRects()
        val mark = KeyboardLayouts.harakatRows.getOrNull(rowIndex)?.getOrNull(markIndex) ?: return null
        val cell = harakatPalette()?.cells?.firstOrNull { it.row == rowIndex && it.mark == mark } ?: return null
        return cell.bounds.centerX() to cell.bounds.centerY()
    }

    internal fun japaneseSmallKanaCellCenterForTesting(rowIndex: Int, markIndex: Int): Pair<Float, Float>? {
        if (rects.isEmpty() && width > 0) computeRects()
        val mark = KeyboardLayouts.japaneseSmallKanaRows.getOrNull(rowIndex)?.getOrNull(markIndex) ?: return null
        val cell = harakatPalette()?.cells?.firstOrNull { it.row == rowIndex && it.mark == mark } ?: return null
        return cell.bounds.centerX() to cell.bounds.centerY()
    }

    internal fun dismissHarakatPopupFromRootTouch(): Boolean {
        if (!harakatPopupVisible) return false
        cancelPress()
        listener?.onHarakatDismissed()
        return true
    }

    private fun hit(x: Float, y: Float): KeyRect? {
        rects.firstOrNull { it.rect.contains(x, y) }?.let { return it }
        // لمس عرضي في فجوة بين المفاتيح أو على الحافة: أقرب مفتاح
        // يكتب بدل أن تضيع النقرة بلا شيء. الحساب نفسه في
        // KeyTouchSensitivityPolicy.nearestRectIndex لكن على
        // المستطيلات مباشرة، بلا بناء قائمة ومصفوفات عند كل لمس
        // في فجوة أو كل حركة انزلاق.
        val expandPx = pad + gap / 2f
        var best: KeyRect? = null
        var bestDistance = Float.MAX_VALUE
        for (kr in rects) {
            val r = kr.rect
            val dx = when {
                x < r.left -> r.left - x
                x > r.right -> x - r.right
                else -> 0f
            }
            val dy = when {
                y < r.top -> r.top - y
                y > r.bottom -> y - r.bottom
                else -> 0f
            }
            if (dx <= expandPx && dy <= expandPx && dx + dy < bestDistance) {
                bestDistance = dx + dy
                best = kr
            }
        }
        return best
    }

    private fun isLetterKey(key: Key): Boolean {
        val text = (key.action as? KeyAction.Text)?.text ?: return false
        return when (layout.id) {
            "ar" -> text.length == 1 && text[0] in '\u0621'..'\u064A'
            "en", "id" -> text.length == 1 && text[0].lowercaseChar() in 'a'..'z'
            "ja" -> JapaneseKanaVariantPolicy.hasVariants(text)
            else -> false
        }
    }

    private fun finishActiveLongPress(cancelled: Boolean) {
        val action = activeLongPressAction ?: return
        val behavior = activeLongPressBehavior ?: return
        activeLongPressAction = null
        activeLongPressBehavior = null
        activeLongPressUndo = false
        h.removeCallbacks(repeat)
        repeating = false
        listener?.onKeyLongPressEnded(action, behavior, cancelled)
    }

    // إبطال المفتاح المضغوط وحده لا اللوحة كلها: لون الضغط يظهر
    // ويزول في إطار خفيف يرسم مفتاحاً واحداً وزخرفة حدوده، فلا
    // يبقى اللون بعد رفع الإصبع بانتظار رسم اللوحة كاملة.
    private fun invalidateKey(kr: KeyRect?) {
        if (kr == null) { invalidate(); return }
        val padPx = dp(2f).toInt() + 1
        invalidate(
            (kr.rect.left.toInt() - padPx).coerceAtLeast(0),
            (kr.rect.top.toInt() - padPx).coerceAtLeast(0),
            (kr.rect.right.toInt() + padPx).coerceAtMost(width),
            (kr.rect.bottom.toInt() + padPx).coerceAtMost(height),
        )
    }

    private fun cancelPress(notifyLongPressEnd: Boolean = true) {
        if (notifyLongPressEnd) finishActiveLongPress(cancelled = true)
        h.removeCallbacks(longPress); h.removeCallbacks(repeat)
        val wasPressed = pressed
        val hadPopup = popupItems.isNotEmpty() || harakatPopupVisible || numberPopupKind != 0 ||
            pinyinTonePopupItems.isNotEmpty()
        pressed = null; repeating = false; popupItems = emptyList(); languagePopupIds = emptyList(); longPressHandled = false
        activeLongPressAction = null; activeLongPressBehavior = null
        activeLongPressUndo = false
        harakatTouchActive = false; dismissingHarakatTouch = false; pressedHarakatIndex = null
        numberPopupTouchActive = false; pressedNumberPopupIndex = null; numberPopupScrolling = false
        spaceStartX = null; spaceSwitched = false; spaceSwipeTargetLabel = null
        activePointerId = -1
        // عند رفع الإصبع أُبطل المفتاح وحده قبل تنفيذ الحرف وصار
        // pressed فارغاً، فلا إبطال للوحة كلها بعده: كان رسم
        // المفاتيح كلها والزخرفة عند كل حرف. لا إبطال إلا لقائمة
        // كانت ظاهرة أو مفتاح كان مضغوطاً فعلاً.
        if (hadPopup) invalidate()
        else if (wasPressed != null) invalidateKey(wasPressed)
    }


    private fun scheduleLongPress(kr: KeyRect) {
        val longPressTarget = LongPressKeyTarget.fromKeyAction(kr.key.action)
        val longPressAction = longPressTarget?.let { KeyboardPreferences.longPressAction(it, preferences) }
        val undoDeletedTextEnabled = longPressTarget?.let {
            KeyboardPreferences.undoDeletedTextOnLongPress(it, preferences)
        } == true
        if (longPressTarget == null && kr.key.popup.isEmpty() && !isLetterKey(kr.key) &&
            kr.key.action != KeyAction.Shift && kr.key.action != KeyAction.SwitchLanguage &&
            digitOfKey(kr.key, kr.rowIndex) == null
        ) return
        val delay = when {
            digitOfKey(kr.key, kr.rowIndex) != null ||
                kr.key.action == KeyAction.SwitchLanguage -> NumberKeyFunctions.LONG_PRESS_MS
            layout.id == "ja" && isLetterKey(kr.key) -> JapaneseKanaVariantPolicy.LONG_PRESS_DELAY_MS
            isLetterKey(kr.key) -> KeyTouchSensitivityPolicy.LETTER_LONG_PRESS_MS
            longPressTarget != null && longPressAction != null -> KeyLongPressSettings.longPressStartDelayMs(
                longPressTarget,
                longPressAction,
                undoDeletedTextEnabled,
            )
            else -> KeyLongPressSettings.STANDARD_LONG_PRESS_DELAY_MS
        }
        h.postDelayed(longPress, delay)
    }

    /** مفتاح بلا مطوّلة ولا بدائل: يكتب عند اللمس فوراً لا عند الرفع. */
    private fun writesOnTouchDown(kr: KeyRect): Boolean =
        kr.key.action is KeyAction.Text && kr.key.popup.isEmpty() &&
            !isLetterKey(kr.key) && digitOfKey(kr.key, kr.rowIndex) == null &&
            !isChinesePinyinTonePickerKey(layout.id, kr.key.action)

    private fun commitSimpleKey(kr: KeyRect) {
        val digit = digitOfKey(kr.key, kr.rowIndex)
        if (digit != null) {
            listener?.onKey(KeyAction.Text(
                NumberKeyFunctions.digitLabel(digit, effectiveArabicDigitRow),
            ))
        } else listener?.onKey(outputAction(kr))
    }

    private fun beginPress(kr: KeyRect, x: Float, pointerId: Int) {
        pressed = kr
        activePointerId = pointerId
        longPressHandled = false
        val longPressTarget = LongPressKeyTarget.fromKeyAction(kr.key.action)
        val longPressAction = longPressTarget?.let { KeyboardPreferences.longPressAction(it, preferences) }
        if (kr.key.action == KeyAction.Backspace) {
            if (longPressAction != KeyLongPressAction.DELETE_BEFORE_CURSOR) {
                listener?.onKey(KeyAction.Backspace)
            }
        } else if (kr.key.action == KeyAction.Space) {
            spaceStartX = x
            spaceSwipeTargetLabel = null
        }
        KeySounds.play(context, preferences.keySound, (outputAction(kr) as? KeyAction.Text)?.text, layout.id,
            private = muteSpeech() || isPrivateField())
        if (writesOnTouchDown(kr)) {
            commitSimpleKey(kr)
            longPressHandled = true
        } else {
            scheduleLongPress(kr)
        }
        // الاهتزاز نفسه بعد كتابة ما يكتب عند اللمس (حذف وبلا
        // بدائل)، فلا يسبق الحرف؛ وبقية المفاتيح عند لمسها كما كان.
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        invalidateKey(kr)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (rects.isEmpty()) computeRects()
                if (pinyinTonePopupItems.isNotEmpty()) {
                    val toneIndex = pinyinTonePopupItemAt(e.x, e.y)
                    if (toneIndex != null) {
                        pinyinToneTouchActive = true
                        pinyinTonePressedIndex = toneIndex
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        invalidate()
                        return true
                    }
                    pinyinTonePopupItems = emptyList()
                    pinyinTonePressedIndex = null
                }
                if (numberPopupKind != 0) {
                    val index = numberPalette()?.itemAt(e.x, e.y)
                    if (index != null) {
                        numberPopupTouchActive = true
                        numberPopupDownY = e.y
                        numberPopupDownScrollY = numberPopupScrollY
                        numberPopupScrolling = false
                        pressedNumberPopupIndex = index
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        invalidate()
                        return true
                    }
                    // نقرة خارج القائمة تغلقها وتكتب المفتاح تحتها
                    // في النقرة نفسها، فلا تضيع نقرة في الإغلاق وحده.
                    numberPopupKind = 0
                    numberPopupAnchor = null
                    invalidate()
                }
                if (harakatPopupVisible) {
                    val markIndex = harakatPalette()?.itemAt(e.x, e.y)
                    if (markIndex != null) {
                        harakatTouchActive = true
                        pressedHarakatIndex = markIndex
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        invalidate()
                        return true
                    }
                    cancelPress()
                    dismissingHarakatTouch = true
                    listener?.onHarakatDismissed()
                    return true
                }
                val kr = hit(e.x, e.y) ?: return true
                beginPress(kr, e.x, e.getPointerId(0))
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // إصبع ثانٍ أثناء الكتابة السريعة: المفتاح الحالي
                // يكتب فوراً ويبدأ الجديد، فلا تضيع نقرة متداخلة.
                val index = e.actionIndex
                val x = e.getX(index)
                val y = e.getY(index)
                val current = pressed
                if (current != null && popupItems.isEmpty() && numberPopupKind == 0 &&
                    !harakatTouchActive && !pinyinToneTouchActive && !spaceSwitched &&
                    current.key.action != KeyAction.Backspace &&
                    (!longPressHandled || writesOnTouchDown(current))
                ) {
                    h.removeCallbacks(longPress)
                    if (!writesOnTouchDown(current)) {
                        if (current.key.action == KeyAction.Space) {
                            listener?.onKey(KeyAction.Space)
                        } else commitSimpleKey(current)
                    }
                    pressed = null
                    spaceStartX = null
                    spaceSwipeTargetLabel = null
                    invalidateKey(current)
                    hit(x, y)?.let { beginPress(it, x, e.getPointerId(index)) }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (numberPopupTouchActive) {
                    val palette = numberPalette()
                    if (palette != null && palette.maxScrollY > 0f &&
                        NumberPopupScroll.isScrollGesture(numberPopupDownY, e.y, dp(8f))
                    ) {
                        // سحب: تمرير داخل حدود اللوحة، لا اختيار عند الرفع.
                        numberPopupScrolling = true
                        numberPopupScrollY = (numberPopupDownScrollY - (e.y - numberPopupDownY))
                            .coerceIn(0f, palette.maxScrollY)
                        pressedNumberPopupIndex = null
                    } else if (!numberPopupScrolling) {
                        val index = palette?.itemAt(e.x, e.y)
                        if (index == pressedNumberPopupIndex) return true
                        pressedNumberPopupIndex = index
                    }
                    invalidate()
                } else if (pinyinToneTouchActive) {
                    val index = pinyinTonePopupItemAt(e.x, e.y)
                    if (index != pinyinTonePressedIndex) {
                        pinyinTonePressedIndex = index
                        invalidate()
                    }
                } else if (dismissingHarakatTouch) {
                    return true
                } else if (harakatTouchActive) {
                    val index = harakatPalette()?.itemAt(e.x, e.y)
                    if (index != pressedHarakatIndex) {
                        pressedHarakatIndex = index
                        invalidate()
                    }
                } else if (popupItems.isNotEmpty()) {
                    val index = ((e.x - popupLeft) / popupItemW).toInt()
                        .coerceIn(0, popupItems.size - 1)
                    if (index != popupIndex) {
                        popupIndex = index
                        invalidate()
                    }
                } else if (spaceStartX != null) {
                    val distance = e.x - spaceStartX!!
                    val changed = KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(distance, dp(40f), languageSwitchEnabled)
                    if (changed != spaceSwitched) {
                        spaceSwitched = changed
                        if (changed) {
                            h.removeCallbacks(longPress)
                            finishActiveLongPress(cancelled = true)
                        }
                    }
                    val label = if (changed) {
                        if (distance > 0f) nextSpaceLabel else previousSpaceLabel
                    } else null
                    // حركة الإصبع على المسافة بلا تغير اسم اللغة:
                    // لا رسم، وعند التغير يُرسم مفتاح المسافة وحده.
                    if (label != spaceSwipeTargetLabel) {
                        spaceSwipeTargetLabel = label
                        pressed?.let { invalidateKey(it) }
                    }
                } else if (pressed != null && pressed?.key?.action != KeyAction.Backspace &&
                    !longPressHandled
                ) {
                    // انزلاق عرضي عن المفتاح: التوجيه للمفتاح الذي
                    // تحته الإصبع الآن بدل إلغاء الضغطة وضياعها،
                    // وإن خرج الإصبع عن اللوحة بقي الأصلي فيكتب
                    // عند الرفع. لا توجيه إلى حذف أو مسافة أو إدخال
                    // حتى لا يحدث فعل ثقيل بانزلاق عرضي.
                    val moveIndex = if (activePointerId >= 0) {
                        e.findPointerIndex(activePointerId)
                    } else -1
                    val moveX = if (moveIndex >= 0) e.getX(moveIndex) else e.x
                    val moveY = if (moveIndex >= 0) e.getY(moveIndex) else e.y
                    val target = hit(moveX, moveY)
                    if (target != null && target !== pressed &&
                        target.key.action is KeyAction.Text
                    ) {
                        val old = pressed
                        h.removeCallbacks(longPress)
                        pressed = target
                        invalidateKey(old)
                        if (writesOnTouchDown(target)) {
                            commitSimpleKey(target)
                            longPressHandled = true
                        } else scheduleLongPress(target)
                        invalidateKey(target)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (activePointerId >= 0 &&
                    e.getPointerId(e.actionIndex) != activePointerId
                ) return true
                val upX = e.getX(e.actionIndex)
                val upY = e.getY(e.actionIndex)
                if (numberPopupTouchActive) {
                    if (numberPopupScrolling) {
                        // كان تمريراً: القائمة تبقى مفتوحة ولا اختيار.
                        numberPopupTouchActive = false
                        numberPopupScrolling = false
                        pressedNumberPopupIndex = null
                        invalidate()
                        return true
                    }
                    val kind = numberPopupKind
                    val cell = numberPalette()?.itemAt(upX, upY)
                        ?.let { numberPalette()?.cells?.getOrNull(it) }
                    numberPopupTouchActive = false
                    pressedNumberPopupIndex = null
                    // نقرة على خيار: تختفي القائمة ويُطبَّق الاختيار.
                    numberPopupKind = 0
                    numberPopupAnchor = null
                    numberPopupScrollY = 0f
                    if (cell != null) {
                        when (kind) {
                            1 -> listener?.onNumberBackgroundSelected(cell.id)
                            3 -> listener?.onNumberFontSelected(cell.id)
                            4 -> listener?.onTemporaryLanguageSelected(cell.id)
                            else -> listener?.onNumberLanguageSelected(cell.id)
                        }
                    }
                    invalidate()
                    return true
                }
                if (pinyinToneTouchActive) {
                    val index = pinyinTonePopupItemAt(upX, upY)
                    pinyinToneTouchActive = false
                    pinyinTonePressedIndex = null
                    pinyinTonePopupItems = emptyList()
                    if (index != null) listener?.onPinyinToneSelected(index)
                    invalidate()
                    return true
                }
                if (dismissingHarakatTouch) {
                    dismissingHarakatTouch = false
                    return true
                }
                if (harakatTouchActive) {
                    val index = harakatPalette()?.itemAt(upX, upY)
                    val mark = index?.let { harakatPalette()?.cells?.getOrNull(it)?.mark }
                    if (mark != null) {
                        harakatPopupVisible = false
                        listener?.onKey(KeyAction.Text(mark))
                    }
                    harakatTouchActive = false
                    pressedHarakatIndex = null
                    invalidate()
                    return true
                }
                val p = pressed
                // لون الضغط يزول فوراً عند الرفع قبل تنفيذ الحرف،
                // فلا يبقى على المفتاح أثناء إرسال الحرف وتحديث
                // الاقتراحات، ويُبطل المفتاح وحده لا اللوحة كلها.
                if (popupItems.isEmpty()) {
                    pressed = null
                    invalidateKey(p)
                }
                val swipeDistance = spaceStartX?.let { upX - it }
                val swipedLanguageId = swipeDistance?.let { distance ->
                    KeyboardLanguagePolicy.languageForSpaceSwipe(
                        distance, dp(40f), currentLanguageId,
                        preferences.enabledKeyboardLanguages, preferences.availableKeyboardLanguages,
                    )
                }
                val switchLanguage = swipedLanguageId != null
                if (popupItems.isNotEmpty()) {
                    val languageId = languagePopupIds.getOrNull(popupIndex)
                    if (languageId != null) listener?.onLanguageSelected(languageId)
                    else listener?.onKey(KeyAction.Text(popupItems[popupIndex]))
                }
                else if (swipedLanguageId != null) listener?.onLanguageSelected(swipedLanguageId)
                else if (
                    p?.key?.action == KeyAction.Backspace &&
                    !repeating &&
                    !longPressHandled &&
                    KeyboardPreferences.longPressAction(LongPressKeyTarget.BACKSPACE, preferences) ==
                    KeyLongPressAction.DELETE_BEFORE_CURSOR
                ) listener?.onKey(KeyAction.Backspace)
                else if (p != null && p.key.action != KeyAction.Backspace && !repeating && !longPressHandled) {
                    if (isChinesePinyinTonePickerKey(layout.id, p.key.action)) {
                        val variants = listener?.pinyinToneVariantsForCurrentInput().orEmpty()
                        showPinyinTonePopup(pinyinTonePickerOptions(variants), p.rect)
                    } else {
                        val digit = digitOfKey(p.key, p.rowIndex)
                        if (digit != null) {
                            listener?.onKey(KeyAction.Text(
                                NumberKeyFunctions.digitLabel(digit, effectiveArabicDigitRow),
                            ))
                        } else listener?.onKey(outputAction(p))
                    }
                }
                finishActiveLongPress(cancelled = switchLanguage)
                cancelPress(notifyLongPressEnd = false)
            }
            MotionEvent.ACTION_CANCEL -> {
                pinyinToneTouchActive = false
                pinyinTonePressedIndex = null
                numberPopupKind = 0
                numberPopupAnchor = null
                numberPopupScrollY = 0f
                cancelPress()
            }
        }
        return true
    }

    private fun showPinyinTonePopup(variants: List<String>, keyRect: RectF) {
        pinyinTonePopupItems = variants.take(4)
        if (pinyinTonePopupItems.size != 4) {
            pinyinTonePopupItems = emptyList()
            return
        }
        val total = pinyinTonePopupItems.size * popupItemW
        popupLeft = (keyRect.centerX() - total / 2).coerceIn(0f, (width - total).coerceAtLeast(0f))
        popupTop = (keyRect.top - keyH - dp(6f)).coerceAtLeast(0f)
        invalidate()
    }

    private fun pinyinTonePopupItemAt(x: Float, y: Float): Int? {
        if (pinyinTonePopupItems.isEmpty()) return null
        val total = pinyinTonePopupItems.size * popupItemW
        if (x < popupLeft || x >= popupLeft + total || y < popupTop || y >= popupTop + keyH) return null
        return ((x - popupLeft) / popupItemW).toInt().coerceIn(0, pinyinTonePopupItems.lastIndex)
    }
}

internal fun isChinesePinyinTonePickerKey(layoutId: String, action: KeyAction): Boolean =
    layoutId == "zh" && action == KeyAction.Text("ǎ")
