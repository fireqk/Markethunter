package com.markethunter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Static glass-like lens surface for the floating control panel.
 * It is drawn entirely with Canvas gradients and highlights; no screen capture is used.
 */
class LensBackground : Drawable() {

    private val rect = RectF()
    private val innerRect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = Color.argb(175, 220, 235, 250)
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.7f
        color = Color.argb(55, 225, 240, 255)
    }
    private val reflectionPath = Path()
    private var drawableAlpha = 255
    private var colorFilter: ColorFilter? = null

    override fun draw(canvas: Canvas) {
        rect.set(bounds)
        if (rect.isEmpty) return

        val radius = 20f
        val save = canvas.save()
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        fillPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(205, 65, 83, 105),
                Color.argb(188, 31, 43, 59),
                Color.argb(205, 17, 25, 38)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        applyPaintState(fillPaint, 255)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        val glowRadius = maxOf(rect.width(), rect.height()) * 0.9f
        glowPaint.shader = RadialGradient(
            rect.left + rect.width() * 0.18f,
            rect.top + rect.height() * 0.05f,
            glowRadius,
            intArrayOf(
                Color.argb(105, 205, 230, 255),
                Color.argb(35, 135, 180, 225),
                Color.argb(0, 100, 145, 195)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        applyPaintState(glowPaint, 255)
        canvas.drawRoundRect(rect, radius, radius, glowPaint)

        reflectionPath.reset()
        reflectionPath.moveTo(rect.left - rect.width() * 0.08f, rect.top + rect.height() * 0.72f)
        reflectionPath.cubicTo(
            rect.left + rect.width() * 0.22f, rect.top + rect.height() * 0.42f,
            rect.left + rect.width() * 0.58f, rect.top + rect.height() * 0.30f,
            rect.right + rect.width() * 0.08f, rect.top + rect.height() * 0.12f
        )
        reflectionPaint.style = Paint.Style.STROKE
        reflectionPaint.strokeWidth = maxOf(8f, rect.height() * 0.22f)
        reflectionPaint.strokeCap = Paint.Cap.ROUND
        reflectionPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(0, 235, 245, 255),
                Color.argb(34, 235, 245, 255),
                Color.argb(7, 235, 245, 255),
                Color.argb(0, 235, 245, 255)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        applyPaintState(reflectionPaint, 255)
        canvas.drawPath(reflectionPath, reflectionPaint)

        innerRect.set(rect)
        innerRect.inset(1.5f, 1.5f)
        canvas.drawRoundRect(rect, radius, radius, rimPaint)
        canvas.drawRoundRect(innerRect, radius - 1f, radius - 1f, innerRimPaint)
        canvas.restoreToCount(save)

        fillPaint.shader = null
        glowPaint.shader = null
        reflectionPaint.shader = null
    }

    private fun applyPaintState(paint: Paint, baseAlpha: Int) {
        paint.alpha = (baseAlpha * drawableAlpha / 255).coerceIn(0, 255)
        paint.colorFilter = colorFilter
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        this.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android graphics API")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
