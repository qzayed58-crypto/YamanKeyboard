package com.yaman.keyboard.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/** Custom-drawn keyboard. Single-pointer; supports long-press popups and backspace repeat. */
class KeyboardView(context: Context) : View(context) {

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

    private var rects: List<KeyRect> = emptyList()
    private var pressed: KeyRect? = null
    private var repeating = false
    private var popupItems: List<String> = emptyList()
    private var popupIndex = 0
    private var popupLeft = 0f
    private var popupTop = 0f

    private val h = Handler(Looper.getMainLooper())
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private val keyH get() = dp(52f)
    private val pad get() = dp(4f)
    private val gap get() = dp(4f)
    private val popupItemW get() = dp(44f)

    private val longPress = Runnable {
        val p = pressed ?: return@Runnable
        if (p.key.popup.isEmpty()) return@Runnable
        popupItems = (listOf(p.key.label) + p.key.popup).map {
            if (shift != ShiftState.OFF) it.uppercase() else it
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
            listener?.onKey(KeyAction.Backspace)
            h.postDelayed(this, 50)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (layout.rows.size * keyH + pad * 2).toInt())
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
                out += KeyRect(k, RectF(x, pad + r * keyH + gap / 2, x + w, pad + (r + 1) * keyH - gap / 2))
                x += w + gap
            }
        }
        rects = out
    }

    private fun labelFor(k: Key): String = when (k.action) {
        is KeyAction.Text -> if (shift != ShiftState.OFF) k.label.uppercase() else k.label
        KeyAction.Enter -> enterLabel
        KeyAction.Space -> spaceLabel
        KeyAction.Shift -> if (shift == ShiftState.CAPS) "⇪" else "⇧"
        else -> k.label
    }

    override fun onDraw(canvas: Canvas) {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = if (dark) 0xFF1B1B1F.toInt() else 0xFFE3E6EE.toInt()
        val keyCol = if (dark) 0xFF3A3B42.toInt() else 0xFFFFFFFF.toInt()
        val specialCol = if (dark) 0xFF2A2B31.toInt() else 0xFFC9CEDB.toInt()
        val pressedCol = 0xFF7C93F0.toInt()
        val textCol = if (dark) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
        canvas.drawColor(bg)
        if (rects.isEmpty() && width > 0) computeRects()
        val radius = dp(8f)

        for (kr in rects) {
            keyPaint.color = when {
                kr === pressed -> pressedCol
                kr.key.action == KeyAction.Shift && shift != ShiftState.OFF -> pressedCol
                kr.key.special -> specialCol
                else -> keyCol
            }
            canvas.drawRoundRect(kr.rect, radius, radius, keyPaint)
            val label = labelFor(kr.key)
            textPaint.color = textCol
            textPaint.textSize = dp(if (label.length > 1 && !label.startsWith("\u0640")) 14f else 21f)
            val fm = textPaint.fontMetrics
            canvas.drawText(label, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2, textPaint)
        }

        if (popupItems.isNotEmpty()) {
            val total = popupItems.size * popupItemW
            keyPaint.color = if (dark) 0xFF4A4C57.toInt() else 0xFFF4F5FA.toInt()
            canvas.drawRoundRect(popupLeft, popupTop, popupLeft + total, popupTop + keyH, radius, radius, keyPaint)
            popupItems.forEachIndexed { i, s ->
                val l = popupLeft + i * popupItemW
                if (i == popupIndex) {
                    keyPaint.color = pressedCol
                    canvas.drawRoundRect(l + 2, popupTop + 2, l + popupItemW - 2, popupTop + keyH - 2, radius, radius, keyPaint)
                }
                textPaint.color = textCol
                textPaint.textSize = dp(22f)
                val fm = textPaint.fontMetrics
                canvas.drawText(s, l + popupItemW / 2, popupTop + keyH / 2 - (fm.ascent + fm.descent) / 2, textPaint)
            }
        }
    }

    private fun hit(x: Float, y: Float) = rects.firstOrNull { it.rect.contains(x, y) }

    private fun cancelPress() {
        h.removeCallbacks(longPress); h.removeCallbacks(repeat)
        pressed = null; repeating = false; popupItems = emptyList(); invalidate()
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
                    h.postDelayed(repeat, 400)
                } else if (kr.key.popup.isNotEmpty()) {
                    h.postDelayed(longPress, 400)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (popupItems.isNotEmpty()) {
                    popupIndex = ((e.x - popupLeft) / popupItemW).toInt().coerceIn(0, popupItems.size - 1)
                    invalidate()
                } else if (pressed != null && hit(e.x, e.y) !== pressed) {
                    cancelPress()
                }
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                if (popupItems.isNotEmpty()) listener?.onKey(KeyAction.Text(popupItems[popupIndex]))
                else if (p != null && !repeating) listener?.onKey(p.key.action)
                cancelPress()
            }
            MotionEvent.ACTION_CANCEL -> cancelPress()
        }
        return true
    }
}
