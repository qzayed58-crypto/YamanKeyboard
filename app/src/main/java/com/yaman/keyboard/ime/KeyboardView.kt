package com.yaman.keyboard.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Custom-drawn key grid. Supports alternatives, repeated delete and swipe-to-switch on Space. */
class KeyboardView(context: android.content.Context) : View(context) {

    interface Listener { fun onKey(action: KeyAction) }
    private class KeyRect(val key: Key, val rect: RectF)

    var listener: Listener? = null
    var layout: KeyboardLayout = KeyboardLayouts.english
        set(v) {
            val changed = field !== v
            field = v
            if (changed) { rects = emptyList(); cancelPress(); requestLayout() }
            invalidate()
        }
    var shift: ShiftState = ShiftState.OFF
        set(v) { field = v; invalidate() }
    var enterLabel: String = "⏎"
        set(v) { field = v; invalidate() }
    var spaceLabel: String = ""
        set(v) { field = v; invalidate() }
    var preferences: KeyboardPreferences = KeyboardPreferences()
        set(v) {
            if (field == v) return
            field = v
            rects = emptyList()
            requestLayout()
            invalidate()
        }

    private var rects: List<KeyRect> = emptyList()
    private var pressed: KeyRect? = null
    private var repeating = false
    private var popupItems: List<String> = emptyList()
    private var popupIndex = 0
    private var popupLeft = 0f
    private var popupTop = 0f
    private var spaceStartX: Float? = null
    private var spaceSwitched = false

    private val h = Handler(Looper.getMainLooper())
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private val keyH get() = dp(preferences.keyHeight.toFloat())
    private val pad get() = dp(4f)
    private val gap get() = dp(preferences.keyGap.toFloat())
    private val popupItemW get() = dp(44f)

    private val longPress = Runnable {
        val p = pressed ?: return@Runnable
        if (p.key.popup.isEmpty()) return@Runnable
        popupItems = (listOf(p.key.label) + p.key.popup).map {
            if (shift != ShiftState.OFF && layout.id != "ar") it.uppercase() else it
        }
        popupIndex = 0
        val total = popupItems.size * popupItemW
        popupLeft = (p.rect.centerX() - total / 2).coerceIn(0f, (width - total).coerceAtLeast(0f))
        popupTop = p.rect.top - keyH - dp(6f)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private val repeat = object : Runnable {
        override fun run() {
            if (!repeating || pressed?.key?.action != KeyAction.Backspace) return
            listener?.onKey(KeyAction.Backspace)
            if (repeating && pressed?.key?.action == KeyAction.Backspace) {
                h.postDelayed(this, KeyboardTiming.BACKSPACE_REPEAT_INTERVAL_MS)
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
            row.forEach { k ->
                val w = avail * k.weight / total
                val top = pad + r * (keyH + gap)
                out += KeyRect(k, RectF(x, top, x + w, top + keyH))
                x += w + gap
            }
        }
        rects = out
    }

    private fun labelFor(k: Key): String = when (k.action) {
        is KeyAction.Text -> if (shift != ShiftState.OFF && layout.id != "ar" && layout.id != "harakat") k.label.uppercase() else k.label
        KeyAction.Enter -> enterLabel
        KeyAction.Space -> if (spaceSwitched) "‹ ${if (spaceLabel == "English") "العربية" else "English"} ›" else "‹ $spaceLabel ›"
        KeyAction.Shift -> if (shift == ShiftState.CAPS) "⇪" else "⇧"
        else -> k.label
    }

    override fun onDraw(canvas: Canvas) {
        val colors = KeyboardThemes.resolve(context, preferences.theme)
        canvas.drawColor(colors.background)
        if (rects.isEmpty() && width > 0) computeRects()
        val radius = dp(8f)

        for (kr in rects) {
            keyPaint.color = when {
                kr === pressed -> colors.accent
                kr.key.action == KeyAction.Shift && shift != ShiftState.OFF -> colors.accent
                kr.key.special -> colors.special
                else -> colors.key
            }
            canvas.drawRoundRect(kr.rect, radius, radius, keyPaint)
            val label = labelFor(kr.key)
            textPaint.color = colors.text
            val fontSize = if (kr.key.action == KeyAction.Space) preferences.fontSize * 0.70f
                else if (label.length > 1 && !label.startsWith("\u0640")) preferences.fontSize * 0.78f
                else preferences.fontSize.toFloat()
            textPaint.textSize = dp(fontSize)
            textPaint.typeface = when {
                preferences.fontWeight >= 650 -> Typeface.create("sans-serif", Typeface.BOLD)
                preferences.fontWeight <= 325 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                else -> Typeface.create("sans-serif", Typeface.NORMAL)
            }
            val fm = textPaint.fontMetrics
            canvas.drawText(label, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2, textPaint)
        }

        if (popupItems.isNotEmpty()) {
            val total = popupItems.size * popupItemW
            keyPaint.color = colors.special
            canvas.drawRoundRect(popupLeft, popupTop, popupLeft + total, popupTop + keyH, radius, radius, keyPaint)
            popupItems.forEachIndexed { i, s ->
                val l = popupLeft + i * popupItemW
                if (i == popupIndex) {
                    keyPaint.color = colors.accent
                    canvas.drawRoundRect(l + 2, popupTop + 2, l + popupItemW - 2, popupTop + keyH - 2, radius, radius, keyPaint)
                }
                textPaint.color = colors.text
                textPaint.textSize = dp(preferences.fontSize.toFloat())
                val fm = textPaint.fontMetrics
                canvas.drawText(s, l + popupItemW / 2, popupTop + keyH / 2 - (fm.ascent + fm.descent) / 2, textPaint)
            }
        }
    }

    private fun hit(x: Float, y: Float) = rects.firstOrNull { it.rect.contains(x, y) }

    private fun cancelPress() {
        h.removeCallbacks(longPress); h.removeCallbacks(repeat)
        pressed = null; repeating = false; popupItems = emptyList()
        spaceStartX = null; spaceSwitched = false
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (rects.isEmpty()) computeRects()
                val kr = hit(e.x, e.y) ?: return true
                pressed = kr
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (kr.key.action == KeyAction.Backspace) {
                    listener?.onKey(KeyAction.Backspace)
                    repeating = true
                    h.postDelayed(repeat, KeyboardTiming.BACKSPACE_INITIAL_HOLD_MS)
                } else if (kr.key.action == KeyAction.Space) {
                    spaceStartX = e.x
                } else if (kr.key.popup.isNotEmpty()) {
                    h.postDelayed(longPress, 400)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (popupItems.isNotEmpty()) {
                    popupIndex = ((e.x - popupLeft) / popupItemW).toInt().coerceIn(0, popupItems.size - 1)
                    invalidate()
                } else if (spaceStartX != null) {
                    val changed = abs(e.x - spaceStartX!!) >= dp(40f)
                    if (changed != spaceSwitched) { spaceSwitched = changed; invalidate() }
                } else if (pressed?.key?.action != KeyAction.Backspace && pressed != null && hit(e.x, e.y) !== pressed) {
                    cancelPress()
                }
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                val switchLanguage = spaceStartX != null && spaceSwitched
                if (popupItems.isNotEmpty()) listener?.onKey(KeyAction.Text(popupItems[popupIndex]))
                else if (switchLanguage) listener?.onKey(KeyAction.SwitchLanguage)
                else if (p != null && !repeating) listener?.onKey(p.key.action)
                cancelPress()
            }
            MotionEvent.ACTION_CANCEL -> cancelPress()
        }
        return true
    }
}
