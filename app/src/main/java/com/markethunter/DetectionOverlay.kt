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

                val centerX = (box.left + box.right) / 2f
                val centerY = (box.top + box.bottom) / 2f - 4f

                canvas.drawRect(
                    RectF(
                        centerX - 16f,
                        centerY - 14f,
                        centerX + 16f,
                        centerY + 14f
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
        for (i in 0 until 3) {
            val incoming = newBoxes.getOrNull(i) ?: continue

            if (i < boxes.size) {
                val previous = boxes[i]
                boxes[i] = if (incoming.detected) {
                    incoming
                } else {
                    previous.copy(detected = false)
                }
            } else {
                boxes.add(incoming)
            }
        }

        while (boxes.size > 3) {
            boxes.removeAt(boxes.lastIndex)
        }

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
