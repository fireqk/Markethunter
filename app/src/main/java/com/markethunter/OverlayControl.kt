package com.markethunter

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class OverlayControl(
    private val context: Context,
    private val onAction: (String) -> Unit
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var attached = false
    private var lastWindowErrorLogAt = 0L

    private val lensBackground = LensBackground()

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 13, 16, 13)
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(130, 35, 35, 38),
                Color.argb(110, 76, 76, 80),
                Color.argb(130, 30, 30, 33)
            )
        ).apply {
            cornerRadius = 20f
            setStroke(1, Color.argb(190, 215, 215, 220))
        }
        elevation = 12f
    }

    private val status = TextView(context).apply {
        text = "MARKET HUNTER"
        textSize = 12f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.08f
        setPadding(3, 2, 3, 12)
    }

    init {
        panel.addView(status)

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        buttons.addView(
            makeButton("Старт", Color.rgb(39, 139, 91)) {
                onAction("start")
            },
            buttonParams()
        )

        buttons.addView(
            makeButton("Пауза", Color.rgb(174, 119, 39)) {
                onAction("pause")
            },
            buttonParams()
        )

        buttons.addView(
            makeButton("Стоп", Color.rgb(177, 61, 76)) {
                onAction("stop")
            },
            buttonParams()
        )

        panel.addView(buttons)
    }

    private fun buttonParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, 44, 1f).apply {
            marginStart = 3
            marginEnd = 3
        }
    }

    private fun makeButton(
        title: String,
        color: Int,
        action: () -> Unit
    ): Button {
        return Button(context).apply {
            text = title
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(
                Color.argb(125, Color.red(color), Color.green(color), Color.blue(color)),
                14
            ).apply {
                setStroke(1, Color.argb(245, Color.red(color), Color.green(color), Color.blue(color)))
            }
            setPadding(4, 0, 4, 0)
            stateListAnimator = null
            setOnClickListener { action() }
        }
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    fun show() {
        if (panel.isAttachedToWindow) {
            attached = true
            return
        }
        attached = false

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 55
        }

        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0

        status.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - startRawX).toInt()
                    params.y = startY + (event.rawY - startRawY).toInt()

                    try {
                        windowManager.updateViewLayout(panel, params)
                    } catch (e: Exception) {
                        logWindowError("Не удалось переместить панель", e)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }

        try {
            windowManager.addView(panel, params)
            attached = true
        } catch (e: Exception) {
            attached = false
            logWindowError("Не удалось показать панель", e)
        }
    }

    fun setLensImage(bitmap: android.graphics.Bitmap) {
        lensBackground.setImage(bitmap)
        panel.background = lensBackground
    }

    fun getPanelBounds(): android.graphics.Rect? {
        if (!panel.isAttachedToWindow || panel.width <= 0 || panel.height <= 0) {
            return null
        }
        val location = IntArray(2)
        panel.getLocationOnScreen(location)
        return android.graphics.Rect(
            location[0],
            location[1],
            location[0] + panel.width,
            location[1] + panel.height
        )
    }

    fun setCaptureHidden(hidden: Boolean) {
        panel.alpha = if (hidden) 0f else 1f
    }

    fun setStatus(text: String) {
        status.text = "MARKET HUNTER • $text"
    }

    fun hide() {
        if (!panel.isAttachedToWindow) {
            attached = false
            return
        }

        try {
            windowManager.removeView(panel)
        } catch (e: Exception) {
            logWindowError("Не удалось скрыть панель", e)
        }

        attached = panel.isAttachedToWindow
    }

    private fun logWindowError(message: String, error: Exception) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastWindowErrorLogAt >= 3000L) {
            lastWindowErrorLogAt = now
            Log.e("MarketHunter", message, error)
        }
    }
}
