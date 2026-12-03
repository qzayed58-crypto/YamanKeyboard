package com.yaman.keyboard.ime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.max

/** Draws a keyboard wallpaper edge-to-edge while preserving the image's aspect ratio. */
internal class KeyboardWallpaperDrawable(internal val bitmap: Bitmap) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        val target = bounds
        if (target.isEmpty || bitmap.width <= 0 || bitmap.height <= 0) return
        val scale = max(
            target.width().toFloat() / bitmap.width,
            target.height().toFloat() / bitmap.height,
        )
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        val left = target.exactCenterX() - width / 2f
        val top = target.exactCenterY() - height / 2f
        val destination = RectF(left, top, left + width, top + height)
        val save = canvas.save()
        canvas.clipRect(target)
        canvas.drawBitmap(bitmap, null, destination, paint)
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
