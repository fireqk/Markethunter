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
import kotlin.math.sqrt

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
    private var sourceWidth = 0
    private var sourceHeight = 0
    private var lastRotation = -1

    private val overlayView = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            if (sourceWidth <= 0 || sourceHeight <= 0) return

            val scaleX = width.toFloat() / sourceWidth
            val scaleY = height.toFloat() / sourceHeight

            for (box in boxes) {
                paint.color = if (box.detected) {
                    Color.rgb(40, 220, 100)
                } else {
                    Color.rgb(240, 65, 65)
                }

                val centerX = (box.left + box.right) / 2f * scaleX
                val centerY = (box.top + box.bottom) / 2f * scaleY - 4f

                canvas.drawRect(
                    RectF(
                        centerX - 19f,
                        centerY - 17f,
                        centerX + 19f,
                        centerY + 17f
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

    fun update(
        newBoxes: List<Box>,
        width: Int,
        height: Int,
        rotation: Int
    ) {
        if (width <= 0 || height <= 0) return

        val orientationChanged =
            width != sourceWidth ||
            height != sourceHeight ||
            rotation != lastRotation

        sourceWidth = width
        sourceHeight = height
        lastRotation = rotation

        for (i in 0 until 3) {
            val incoming = newBoxes.getOrNull(i) ?: continue

            if (orientationChanged || i >= boxes.size) {
                if (i < boxes.size) {
                    boxes[i] = incoming
                } else {
                    boxes.add(incoming)
                }
                continue
            }

            val previous = boxes[i]

            if (!incoming.detected) {
                boxes[i] = previous.copy(detected = false)
                continue
            }

            val oldX = (previous.left + previous.right) / 2f
            val oldY = (previous.top + previous.bottom) / 2f
            val newX = (incoming.left + incoming.right) / 2f
            val newY = (incoming.top + incoming.bottom) / 2f

            val dx = newX - oldX
            val dy = newY - oldY
            val distance = sqrt(dx * dx + dy * dy)

            if (distance < 3f) {
                boxes[i] = previous.copy(detected = true)
            } else {
                val smoothX = oldX + dx * 0.22f
                val smoothY = oldY + dy * 0.22f

                boxes[i] = Box(
                    smoothX - 19f,
                    smoothY - 17f,
                    smoothX + 19f,
                    smoothY + 17f,
                    true
                )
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
