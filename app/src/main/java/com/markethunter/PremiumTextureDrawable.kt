package com.markethunter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

class PremiumTextureDrawable(
    private val radius: Float = 0f,
    private val redAccent: Boolean = false
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return

        val rect = RectF(b)
        val shape = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        val save = canvas.save()
        canvas.clipPath(shape)

        paint.shader = LinearGradient(
            0f, 0f, b.width().toFloat(), b.height().toFloat(),
            if (redAccent) intArrayOf(
                Color.rgb(65, 24, 19),
                Color.rgb(19, 9, 8),
                Color.rgb(42, 13, 10)
            ) else intArrayOf(
                Color.rgb(49, 40, 29),
                Color.rgb(10, 10, 9),
                Color.rgb(30, 25, 19)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        canvas.drawRect(rect, paint)
        paint.shader = null

        val w = b.width().toFloat()
        val h = b.height().toFloat()

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        val positions = floatArrayOf(
            -0.30f, -0.05f, 0.19f, 0.43f, 0.68f, 0.92f, 1.16f
        )

        for ((index, position) in positions.withIndex()) {
            val x = position * w
            val path = Path().apply {
                moveTo(x, h * 0.08f)
                cubicTo(
                    x + w * 0.12f, h * 0.32f,
                    x - w * 0.08f, h * 0.65f,
                    x + w * 0.16f, h * 1.08f
                )
            }

            paint.color = Color.argb(
                if (index % 2 == 0) 24 else 13,
                190, 177, 151
            )
            paint.strokeWidth = if (index % 2 == 0) 3.2f else 1.5f
            canvas.drawPath(path, paint)

            if (index % 2 == 0) {
                paint.color = Color.argb(95, 214, 177, 106)
                paint.strokeWidth = 0.8f
                canvas.drawPath(path, paint)
            }
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb(35, 255, 226, 170)
        canvas.drawLine(0f, h * 0.03f, w, h * 0.03f, paint)

        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(25, 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb(35, 214, 177, 106)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        if (radius > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f
            paint.color = Color.argb(190, 190, 145, 78)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
