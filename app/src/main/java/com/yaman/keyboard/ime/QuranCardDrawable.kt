package com.yaman.keyboard.ime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.min

/** Draws a scalable parchment plaque with gilded, style-specific Quranic ornament. */
internal class QuranCardDrawable(
    private val style: QuranDisplayStyle,
    private val density: Float,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ornamentColor = Color.parseColor(style.ornament)
    private val radius = 11f * density
    private var drawableAlpha = 255

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        val save = canvas.save()
        paint.alpha = drawableAlpha
        val rect = RectF(bounds)
        val inset = 1.4f * density
        val card = RectF(rect).apply { inset(inset, inset) }

        // Soft parchment, enclosed by a heavier outer gold line and a fine inner keyline.
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            card.left, card.top, card.left, card.bottom,
            intArrayOf(Color.parseColor(style.verseStart), Color.parseColor(style.verseEnd)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(card, radius, radius, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f * density
        paint.color = Color.parseColor(style.verseStroke)
        paint.alpha = drawableAlpha
        canvas.drawRoundRect(card, radius, radius, paint)
        val inner = RectF(card).apply { inset(3.1f * density, 3.1f * density) }
        paint.strokeWidth = .75f * density
        paint.color = ornamentColor
        canvas.drawRoundRect(inner, radius * .76f, radius * .76f, paint)

        drawGildedEdge(canvas, card)
        drawEndScrolls(canvas, card)

        val motifSize = min(12.5f * density, rect.height() * .24f).coerceAtLeast(4f * density)
        drawSideMotif(canvas, card.left + 13f * density, card.centerY(), motifSize)
        drawSideMotif(canvas, card.right - 13f * density, card.centerY(), motifSize)
        canvas.restoreToCount(save)
    }

    private fun drawGildedEdge(canvas: Canvas, card: RectF) {
        val left = card.left + 23f * density
        val right = card.right - 23f * density
        if (right <= left) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .72f * density
        paint.color = ornamentColor
        paint.alpha = drawableAlpha * 205 / 255
        val top = card.top + 5.1f * density
        val bottom = card.bottom - 5.1f * density
        canvas.drawLine(left, top, right, top, paint)
        canvas.drawLine(left, bottom, right, bottom, paint)

        // Small lozenges break the long rules into the delicate repeating trim in the reference.
        val step = 18f * density
        var x = left + step * .55f
        while (x < right - step * .45f) {
            drawDiamond(canvas, x, top, 1.25f * density)
            drawDiamond(canvas, x, bottom, 1.25f * density)
            x += step
        }
        paint.style = Paint.Style.FILL
        paint.alpha = drawableAlpha
        drawDiamond(canvas, left, top, 1.65f * density)
        drawDiamond(canvas, right, top, 1.65f * density)
        drawDiamond(canvas, left, bottom, 1.65f * density)
        drawDiamond(canvas, right, bottom, 1.65f * density)
    }

    private fun drawEndScrolls(canvas: Canvas, card: RectF) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .78f * density
        paint.color = ornamentColor
        paint.alpha = drawableAlpha * 218 / 255
        val top = card.top + 8f * density
        val bottom = card.bottom - 8f * density
        if (bottom <= top) return
        drawCurl(canvas, card.left + 5f * density, top, bottom, 4.8f * density)
        drawCurl(canvas, card.right - 5f * density, top, bottom, 4.8f * density)
        paint.alpha = drawableAlpha
    }

    private fun drawSideMotif(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .92f * density
        paint.color = ornamentColor
        paint.alpha = drawableAlpha
        when (style.id) {
            QuranDisplayStyles.GREEN -> drawVineFlower(canvas, cx, cy, size)
            QuranDisplayStyles.PURPLE -> drawEightPointStar(canvas, cx, cy, size, 1.18f)
            QuranDisplayStyles.CREAM -> drawRosette(canvas, cx, cy, size)
            else -> drawGeometricFlower(canvas, cx, cy, size)
        }
    }

    private fun drawVineFlower(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val stem = Path().apply {
            moveTo(cx, cy - size)
            cubicTo(cx - size * .22f, cy - size * .35f, cx + size * .22f, cy + size * .35f, cx, cy + size)
        }
        canvas.drawPath(stem, paint)
        for (side in listOf(-1f, 1f)) {
            for (level in listOf(-.55f, .25f)) {
                val leaf = Path().apply {
                    moveTo(cx, cy + size * level)
                    cubicTo(
                        cx + side * size * .9f, cy + size * (level - .45f),
                        cx + side * size * 1.05f, cy + size * (level + .18f),
                        cx, cy + size * (level + .34f),
                    )
                    close()
                }
                canvas.drawPath(leaf, paint)
            }
        }
        canvas.drawCircle(cx, cy, size * .19f, paint)
    }

    private fun drawEightPointStar(canvas: Canvas, cx: Float, cy: Float, size: Float, outerScale: Float) {
        val star = Path()
        for (point in 0 until 16) {
            val angle = Math.PI * point / 8.0 - Math.PI / 2.0
            val radius = size * if (point % 2 == 0) outerScale else .58f
            val x = cx + kotlin.math.cos(angle).toFloat() * radius
            val y = cy + kotlin.math.sin(angle).toFloat() * radius
            if (point == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        canvas.drawPath(star, paint)
        canvas.drawCircle(cx, cy, size * .48f, paint)
        canvas.drawCircle(cx, cy, size * .16f, paint)
    }

    private fun drawRosette(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        for (petal in 0 until 8) {
            canvas.save()
            canvas.rotate(petal * 45f, cx, cy)
            canvas.drawOval(
                RectF(cx - size * .23f, cy - size * 1.05f, cx + size * .23f, cy + size * .18f),
                paint,
            )
            canvas.restore()
        }
        canvas.drawCircle(cx, cy, size * .24f, paint)
        canvas.drawCircle(cx, cy, size * .08f, paint)
    }

    private fun drawGeometricFlower(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        drawEightPointStar(canvas, cx, cy, size, 1.34f)
        for (angle in listOf(0f, 90f, 180f, 270f)) {
            canvas.save()
            canvas.rotate(angle, cx, cy)
            val leaf = Path().apply {
                moveTo(cx, cy - size * .45f)
                cubicTo(cx + size * .28f, cy - size * .95f, cx + size * .76f, cy - size * .95f, cx + size * .95f, cy - size * .4f)
                cubicTo(cx + size * .6f, cy - size * .48f, cx + size * .25f, cy - size * .24f, cx, cy - size * .45f)
            }
            canvas.drawPath(leaf, paint)
            canvas.restore()
        }
    }

    private fun drawDiamond(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val diamond = Path().apply {
            moveTo(cx, cy - size)
            lineTo(cx + size * .72f, cy)
            lineTo(cx, cy + size)
            lineTo(cx - size * .72f, cy)
            close()
        }
        canvas.drawPath(diamond, paint)
    }

    private fun drawCurl(canvas: Canvas, x: Float, top: Float, bottom: Float, size: Float) {
        paint.style = Paint.Style.STROKE
        val mid = (top + bottom) / 2f
        val sign = if (x < bounds.centerX()) 1f else -1f
        val path = Path().apply {
            moveTo(x, top)
            cubicTo(x + sign * size, top + size, x + sign * size, mid - size, x, mid)
            cubicTo(x - sign * size * .62f, mid + size, x + sign * size, bottom - size, x, bottom)
        }
        canvas.drawPath(path, paint)
        val leaf = Path().apply {
            moveTo(x, mid - size * .35f)
            quadTo(x + sign * size * .95f, mid - size * .35f, x + sign * size * .7f, mid + size * .35f)
            quadTo(x + sign * size * .15f, mid + size * .35f, x, mid - size * .35f)
        }
        canvas.drawPath(leaf, paint)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        paint.alpha = drawableAlpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
