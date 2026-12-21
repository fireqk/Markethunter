package com.markethunter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class DetectionOverlay(private val context: Context) {

    data class Box(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val detected: Boolean
    )

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val boxes = mutableListOf<Box>()
    private var attached = false

    private val overlayView = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            for (box in boxes) {
                paint.color = if (box.detected) {
                    Color.rgb(40, 220, 100)
                } else {
                    Color.rgb(240, 65, 65)
                }

                canvas.drawRect(
                    RectF(
                        (box.left + box.right) / 2f - (box.right - box.left) / 4f,
                        (box.top + box.bottom) / 2f - (box.bottom - box.top) / 4f - 4f,
                        (box.left + box.right) / 2f + (box.right - box.left) / 4f,
                        (box.top + box.bottom) / 2f + (box.bottom - box.top) / 4f - 4f
                    ),
                    paint
                )
            }
        }
    }

    fun show() {
        if (attached) return

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        try {
            windowManager.addView(overlayView, params)
            attached = true
        } catch (_: Exception) {
            attached = false
        }
    }

    fun update(newBoxes: List<Box>) {
        boxes.clear()
        boxes.addAll(newBoxes)
        overlayView.invalidate()
    }

    fun hide() {
        if (attached) {
            try {
                windowManager.removeView(overlayView)
            } catch (_: Exception) {
            }
            attached = false
        }
    }
}
