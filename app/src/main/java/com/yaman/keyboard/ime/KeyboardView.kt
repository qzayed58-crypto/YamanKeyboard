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
    private data class HarakatPalette(
        val left: Float, val top: Float, val cellWidth: Float, val cellHeight: Float,
        val padding: Float, val gap: Float, val columns: Int, val rows: Int,
    ) {
        val width get() = padding * 2 + columns * cellWidth + (columns - 1) * gap
        val height get() = padding * 2 + rows * cellHeight + (rows - 1) * gap
        val bounds get() = RectF(left, top, left + width, top + height)
        fun itemAt(x: Float, y: Float): Int? {
            if (!bounds.contains(x, y)) return null
            val localX = x - left - padding
            val localY = y - top - padding
            if (localX < 0f || localY < 0f) return null
            val col = (localX / (cellWidth + gap)).toInt()
            val row = (localY / (cellHeight + gap)).toInt()
            if (col !in 0 until columns || row !in 0 until rows) return null
            if (localX - col * (cellWidth + gap) > cellWidth ||
                localY - row * (cellHeight + gap) > cellHeight) return null
            val index = row * columns + col
            return index.takeIf { it < KeyboardLayouts.harakatMarks.size }
        }
    }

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
    var harakatPopupVisible: Boolean = false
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
    private var harakatTouchActive = false
    private var pressedHarakatIndex: Int? = null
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
            val diacriticLabel = isHarakatLabel(label)
            val fontSize = when {
                diacriticLabel -> (preferences.fontSize * 1.45f).coerceAtLeast(27f)
                kr.key.action == KeyAction.Space -> preferences.fontSize * 0.70f
                label.length > 1 -> preferences.fontSize * 0.78f
                else -> preferences.fontSize.toFloat()
            }
            textPaint.textSize = dp(fontSize)
            textPaint.typeface = when {
                preferences.fontWeight >= 650 -> Typeface.create("sans-serif", Typeface.BOLD)
                preferences.fontWeight <= 325 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                else -> Typeface.create("sans-serif", Typeface.NORMAL)
            }
            val fm = textPaint.fontMetrics
            if (diacriticLabel) drawMarkLabel(canvas, label, kr.rect.centerX(), kr.rect.centerY(), fontSize)
            else canvas.drawText(label, kr.rect.centerX(), kr.rect.centerY() - (fm.ascent + fm.descent) / 2, textPaint)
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

        harakatPalette()?.let { palette ->
            keyPaint.color = colors.special
            canvas.drawRoundRect(palette.bounds, dp(8f), dp(8f), keyPaint)
            KeyboardLayouts.harakatMarks.forEachIndexed { index, mark ->
                val row = index / palette.columns
                val col = index % palette.columns
                val left = palette.left + palette.padding + col * (palette.cellWidth + palette.gap)
                val top = palette.top + palette.padding + row * (palette.cellHeight + palette.gap)
                val cell = RectF(left, top, left + palette.cellWidth, top + palette.cellHeight)
                keyPaint.color = if (index == pressedHarakatIndex) colors.accent else colors.key
                canvas.drawRoundRect(cell, dp(5f), dp(5f), keyPaint)
                textPaint.color = colors.text
                textPaint.typeface = if (preferences.fontWeight >= 650)
                    Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
                drawMarkLabel(canvas, mark, cell.centerX(), cell.centerY(), (preferences.fontSize * 1.5f).coerceAtLeast(27f))
            }
        }
    }

    private fun isHarakatLabel(text: String): Boolean = text.isNotEmpty() && text.all {
        it in '\u064B'..'\u0658' || it == '\u0670'
    }

    private fun drawMarkLabel(canvas: Canvas, mark: String, centerX: Float, centerY: Float, size: Float) {
        textPaint.textSize = dp(size)
        val fm = textPaint.fontMetrics
        canvas.drawText(mark, centerX, centerY - (fm.ascent + fm.descent) / 2, textPaint)
    }

    private fun harakatPalette(): HarakatPalette? {
        if (!harakatPopupVisible || width <= 0 || rects.isEmpty()) return null
        val columns = 7
        val rows = (KeyboardLayouts.harakatMarks.size + columns - 1) / columns
        val padding = dp(6f)
        val gap = dp(2f)
        val available = (width - 2 * pad - 2 * padding - (columns - 1) * gap).coerceAtLeast(dp(24f) * columns)
        val cellWidth = minOf(dp(40f), available / columns)
        val cellHeight = dp(36f)
        val paletteWidth = padding * 2 + columns * cellWidth + (columns - 1) * gap
        val paletteHeight = padding * 2 + rows * cellHeight + (rows - 1) * gap
        val anchor = rects.firstOrNull { it.key.action == KeyAction.SwitchHarakat }?.rect
            ?: rects.firstOrNull { it.key.action == KeyAction.Space }?.rect
        val centerX = anchor?.centerX() ?: width / 2f
        val left = (centerX - paletteWidth / 2).coerceIn(0f, (width - paletteWidth).coerceAtLeast(0f))
        val desiredTop = (anchor?.top ?: height.toFloat()) - paletteHeight - dp(6f)
        val top = desiredTop.coerceIn(0f, (height - paletteHeight).coerceAtLeast(0f))
        return HarakatPalette(left, top, cellWidth, cellHeight, padding, gap, columns, rows)
    }

    private fun hit(x: Float, y: Float) = rects.firstOrNull { it.rect.contains(x, y) }

    private fun cancelPress() {
        h.removeCallbacks(longPress); h.removeCallbacks(repeat)
        pressed = null; repeating = false; popupItems = emptyList()
        harakatTouchActive = false; pressedHarakatIndex = null
        spaceStartX = null; spaceSwitched = false
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (rects.isEmpty()) computeRects()
                val palette = harakatPalette()
                if (palette?.bounds?.contains(e.x, e.y) == true) {
                    harakatTouchActive = true
                    pressedHarakatIndex = palette.itemAt(e.x, e.y)
                    if (pressedHarakatIndex != null) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    invalidate()
                    return true
                }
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
                if (harakatTouchActive) {
                    pressedHarakatIndex = harakatPalette()?.itemAt(e.x, e.y)
                    invalidate()
                } else if (popupItems.isNotEmpty()) {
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
                if (harakatTouchActive) {
                    val index = harakatPalette()?.itemAt(e.x, e.y)
                    if (index != null) listener?.onKey(KeyAction.Text(KeyboardLayouts.harakatMarks[index]))
                    harakatTouchActive = false
                    pressedHarakatIndex = null
                    invalidate()
                    return true
                }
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
