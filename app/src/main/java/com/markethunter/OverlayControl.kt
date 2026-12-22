package com.markethunter

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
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

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(12, 10, 12, 10)
        setBackgroundColor(Color.rgb(28, 27, 43))
    }

    private val status = TextView(context).apply {
        text = "MARKET HUNTER • ГОТОВ"
        textSize = 12f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(4, 4, 4, 10)
    }

    private var attached = false

    init {
        panel.addView(status)

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        buttons.addView(makeButton("Старт", "#397D55") {
            onAction("start")
        })
        buttons.addView(makeButton("Пауза", "#A87528") {
            onAction("pause")
        })
        buttons.addView(makeButton("Стоп", "#A83F49") {
            onAction("stop")
        })

        panel.addView(buttons)
    }

    private fun makeButton(
        title: String,
        color: String,
        action: () -> Unit
    ): Button {
        return Button(context).apply {
            text = title
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor(color))
            setOnClickListener { action() }
        }
    }

    fun show() {
        if (attached) return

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

        try {
            windowManager.addView(panel, params)
            attached = true
        } catch (_: Exception) {
            attached = false
        }
    }

    fun setStatus(text: String) {
        status.text = "MARKET HUNTER • $text"
    }

    fun hide() {
        if (!attached) return
        try {
            windowManager.removeView(panel)
        } catch (_: Exception) {
        }
        attached = false
    }
}
