package com.markethunter

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.Build

class LensBackground : Drawable() {

    private var bitmap: Bitmap? = null
    private val boundsRect = RectF()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(28, 210, 225, 255)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 215, 225, 240)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }

    private val shaderSource = """
        uniform shader image;
        uniform float2 size;

        half4 main(float2 p) {
            float2 center = size * 0.5;
            float scale = min(size.x, size.y);
            float2 q = (p - center) / scale;
            float r = length(q);
            float edge = exp(-pow((r - 0.38) / 0.22, 2.0));
            float2 direction = normalize(q + float2(0.0001, 0.0001));
            float2 samplePoint = p + direction * edge * 10.0;
            return image.eval(samplePoint);
        }
    """

    private val runtimeShader: RuntimeShader? =
        if (Build.VERSION.SDK_INT >= 33) RuntimeShader(shaderSource) else null

    fun setImage(source: Bitmap) {
        if (bitmap !== source) {
            bitmap?.takeIf { !it.isRecycled }?.recycle()
            bitmap = source
        }
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val source = bitmap ?: return
        if (source.isRecycled) return

        boundsRect.set(bounds)

        val shader = runtimeShader
        if (shader != null) {
            shader.setInputShader(
                "image",
                BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            )
            shader.setFloatUniform(
                "size",
                boundsRect.width(),
                boundsRect.height()
            )
            paint.shader = shader
        } else {
            paint.shader = BitmapShader(
                source,
                Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP
            )
        }

        canvas.drawRoundRect(boundsRect, 20f, 20f, paint)
        paint.shader = null
        canvas.drawRoundRect(boundsRect, 20f, 20f, tintPaint)
        canvas.drawRoundRect(boundsRect, 20f, 20f, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        tintPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android graphics API")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
