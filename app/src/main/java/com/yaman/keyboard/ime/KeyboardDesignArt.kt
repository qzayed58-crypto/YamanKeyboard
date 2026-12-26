package com.yaman.keyboard.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** مجموعة حروف متصلة بلون واحد: عدد حروفها وعرضها في الرسم الأصلي. */
internal data class DesignGroup(val size: Int, val width: Int)

internal data class KeyboardDesignArtSpec(
    val id: String,
    val arabicFont: String,
    val letterColor: Int,
    val plainTextColor: Int,
    val rows: List<List<DesignGroup>>,
)

/**
 * رسوم التصاميم الأصلية في assets/designs: خلفية اللوحة كاملة، وصورة لكل
 * مجموعة حروف متصلة، وصورة لكل مفتاح منفرد، فتظهر كما رُسمت تماماً.
 */
internal object KeyboardDesignArt {
    private val byId = KeyboardDesignArtData.all.associateBy { it.id }
    fun byId(id: String): KeyboardDesignArtSpec? = byId[id]

    /** هامش الظل حول كل قطعة، بوحدات الرسم الأصلي. */
    private const val MARGIN = 20f
    private const val ROW_HEIGHT = 178f
    private const val PLAIN_HEIGHT = 163f

    private val plainSizes = mapOf(
        "number" to (119f to ROW_HEIGHT), "backspace" to (222f to ROW_HEIGHT),
        "symbols" to (186f to PLAIN_HEIGHT), "language" to (148f to PLAIN_HEIGHT),
        "comma" to (122f to PLAIN_HEIGHT), "space" to (460f to PLAIN_HEIGHT),
        "harakat" to (129f to PLAIN_HEIGHT), "enter" to (180f to PLAIN_HEIGHT),
    )

    private var cachedTheme = ""
    private val cache = HashMap<String, Bitmap?>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun bitmap(context: Context, theme: String, name: String): Bitmap? {
        if (theme != cachedTheme) {
            cache.clear()
            cachedTheme = theme
        }
        return cache.getOrPut(name) {
            runCatching {
                context.assets.open("designs/$theme/$name.webp").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }

    fun backdrop(context: Context, theme: String): Drawable? =
        bitmap(context, theme, "bg")?.let(::Backdrop)

    private fun drawPiece(canvas: Canvas, image: Bitmap, rect: RectF, width: Float, height: Float) {
        val dx = MARGIN * rect.width() / width
        val dy = MARGIN * rect.height() / height
        canvas.drawBitmap(image, null, RectF(rect.left - dx, rect.top - dy, rect.right + dx, rect.bottom + dy), paint)
    }

    /** يرسم مجموعة متصلة على [rect]؛ يعيد false إن تعذر تحميل صورتها. */
    fun drawGroup(context: Context, canvas: Canvas, spec: KeyboardDesignArtSpec, row: Int, index: Int, rect: RectF): Boolean {
        val image = bitmap(context, spec.id, "r${row}g$index") ?: return false
        drawPiece(canvas, image, rect, spec.rows[row][index].width.toFloat(), ROW_HEIGHT)
        return true
    }

    fun drawPlain(context: Context, canvas: Canvas, spec: KeyboardDesignArtSpec, name: String, rect: RectF): Boolean {
        val (width, height) = plainSizes[name] ?: return false
        val image = bitmap(context, spec.id, name) ?: return false
        drawPiece(canvas, image, rect, width, height)
        return true
    }

    private class Backdrop(private val image: Bitmap) : Drawable() {
        private val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        override fun draw(canvas: Canvas) {
            canvas.drawBitmap(image, null, bounds, backdropPaint)
        }
        override fun setAlpha(alpha: Int) { backdropPaint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { backdropPaint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}
