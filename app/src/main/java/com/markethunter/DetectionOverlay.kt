package com.markethunter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.util.Log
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
    private var boxesVisible = true
    private var targetX: Float? = null
    private var targetY: Float? = null
    private var okMarkerX: Float? = null
    private var okMarkerY: Float? = null
    private var okColorDetected = false
    private var inspectMarkerX: Float? = null
    private var inspectMarkerY: Float? = null
    private var inspectColorDetected = false
    private val buttonBoxes = mutableListOf<Box>()
    private var attached = false
    private var lastWindowErrorLogAt = 0L
    private var sourceWidth = 0
    private var sourceHeight = 0
    private var lastRotation = -1

    private val overlayView = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            if (sourceWidth <= 0 || sourceHeight <= 0) return

            val scaleX = width.toFloat() / sourceWidth
            val scaleY = height.toFloat() / sourceHeight

            if (boxesVisible) {
                for (box in boxes) {
                paint.color = if (box.detected) {
                    Color.rgb(40, 220, 100)
                } else {
                    Color.rgb(240, 65, 65)
                }

                val centerX = (box.left + box.right) / 2f
                val centerY = (box.top + box.bottom) / 2f

                canvas.drawRect(
                    RectF(
                        (centerX - 67f) * scaleX,
                        (centerY - 40.5f) * scaleY,
                        (centerX - 10f) * scaleX,
                        (centerY + 10.5f) * scaleY
                    ),
                    paint
                )
                }
            }

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = Color.YELLOW

            val markers = listOf(Pair(targetX, targetY))

            for ((mx, my) in markers) {
                if (mx != null && my != null) {
                    canvas.drawCircle(mx * scaleX, my * scaleY, 12f, paint)
                    canvas.drawLine(
                        (mx - 18f) * scaleX, my * scaleY,
                        (mx + 18f) * scaleX, my * scaleY, paint
                    )
                    canvas.drawLine(
                        mx * scaleX, (my - 18f) * scaleY,
                        mx * scaleX, (my + 18f) * scaleY, paint
                    )
                }
            }

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            if (inspectMarkerX != null && inspectMarkerY != null) {
                paint.color = if (inspectColorDetected) {
                    Color.rgb(40, 220, 100)
                } else {
                    Color.rgb(240, 65, 65)
                }
                canvas.drawCircle(
                    inspectMarkerX!! * scaleX,
                    inspectMarkerY!! * scaleY,
                    75f * ((scaleX + scaleY) / 2f),
                    paint
                )
            }

            if (okMarkerX != null && okMarkerY != null) {
                paint.color = if (okColorDetected) {
                    Color.rgb(40, 220, 100)
                } else {
                    Color.rgb(240, 65, 65)
                }
                canvas.drawOval(
                    RectF(
                        (okMarkerX!! - 24f) * scaleX,
                        (okMarkerY!! - 24f) * scaleY,
                        (okMarkerX!! + 24f) * scaleX,
                        (okMarkerY!! + 24f) * scaleY
                    ),
                    paint
                )
            }

            paint.color = Color.rgb(40, 190, 255)
            for (box in buttonBoxes) {
                canvas.drawRect(
                    RectF(
                        box.left * scaleX,
                        box.top * scaleY,
                        box.right * scaleX,
                        box.bottom * scaleY
                    ),
                    paint
                )
            }
        }
    }

    fun setBoxesVisible(visible: Boolean) {
        boxesVisible = visible
        overlayView.invalidate()
    }

    fun updateTargetPoint(x: Float?, y: Float?) {
        targetX = x
        targetY = y
        overlayView.invalidate()
    }

    fun updateActionMarkers(
        okX: Float?,
        okY: Float?,
        okDetected: Boolean
    ) {
        if (okX != null && okY != null) {
            okMarkerX = okX
            okMarkerY = okY
        }
        okColorDetected = okDetected
        overlayView.invalidate()
    }

    fun updateInspectMarker(x: Float?, y: Float?, detected: Boolean) {
        inspectMarkerX = x
        inspectMarkerY = y
        inspectColorDetected = detected
        overlayView.invalidate()
    }

    fun mapPointToOverlay(x: Float, y: Float): Pair<Float, Float>? {
        if (sourceWidth <= 0 || sourceHeight <= 0 || overlayView.width <= 0 || overlayView.height <= 0) return null
        val scaleX = overlayView.width.toFloat() / sourceWidth
        val scaleY = overlayView.height.toFloat() / sourceHeight
        val location = IntArray(2)
        overlayView.getLocationOnScreen(location)
        return Pair(
            location[0] + x * scaleX,
            location[1] + y * scaleY
        )
    }

    fun updateButtons(newButtons: List<Box>) {
        buttonBoxes.clear()
        buttonBoxes.addAll(newButtons)
        overlayView.invalidate()
    }

    fun show() {
        if (overlayView.isAttachedToWindow) {
            attached = true
            return
        }
        attached = false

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
        } catch (e: Exception) {
            attached = false
            logWindowError("Не удалось показать рамки", e)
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

        if (orientationChanged || boxes.isEmpty()) {
            boxes.clear()
            for (i in 0 until 3) {
                newBoxes.getOrNull(i)?.let { boxes.add(it) }
            }
        } else {
            for (i in 0 until minOf(3, boxes.size, newBoxes.size)) {
                boxes[i] = boxes[i].copy(
                    detected = newBoxes[i].detected
                )
            }
        }

        while (boxes.size > 3) {
            boxes.removeAt(boxes.lastIndex)
        }

        overlayView.invalidate()
    }

    fun hide() {
        if (!overlayView.isAttachedToWindow) {
            attached = false
            return
        }

        try {
            windowManager.removeView(overlayView)
        } catch (e: Exception) {
            logWindowError("Не удалось скрыть рамки", e)
        }

        attached = overlayView.isAttachedToWindow
    }

    private fun logWindowError(message: String, error: Exception) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastWindowErrorLogAt >= 3000L) {
            lastWindowErrorLogAt = now
            Log.e("MarketHunter", message, error)
        }
    }
}
