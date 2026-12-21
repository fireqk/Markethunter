package com.markethunter

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var overlayStatus: TextView

    private val prefs by lazy {
        getSharedPreferences("mh", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
            setBackgroundColor(Color.rgb(17, 16, 29))
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = TextView(this).apply {
            text = "MARKET HUNTER"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        content.addView(title)

        val subtitle = TextView(this).apply {
            text = "Помощник для рынка Standoff 2"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 6, 0, 24)
        }
        content.addView(subtitle)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 16)
            background = rounded(Color.rgb(35, 32, 55), 18)
        }

        card.addView(sectionTitle("Состояние"))
        status = infoText()
        card.addView(status)
        overlayStatus = infoText()
        card.addView(overlayStatus)
        content.addView(card)

        addSpace(content, 18)
        content.addView(sectionTitle("Разрешения"))

        content.addView(makeButton("1. Включить специальные возможности") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        content.addView(makeButton("2. Разрешить отображение поверх окон") {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        })

        addSpace(content, 18)
        content.addView(sectionTitle("Управление"))

        content.addView(makeButton("Показать панель управления") {
            prefs.edit()
                .putBoolean("show_overlay_requested", true)
                .apply()
            refreshStatus()
        })

        content.addView(makeButton("Запустить сканирование") {
            prefs.edit()
                .putBoolean("enabled", true)
                .putBoolean("paused", false)
                .apply()
            refreshStatus()
        })

        content.addView(makeButton("Пауза") {
            prefs.edit()
                .putBoolean("enabled", true)
                .putBoolean("paused", true)
                .apply()
            refreshStatus()
        })

        content.addView(makeButton("Остановить") {
            prefs.edit()
                .putBoolean("enabled", false)
                .putBoolean("paused", false)
                .apply()
            refreshStatus()
        })

        addSpace(content, 20)

        val note = TextView(this).apply {
            text = "Версия 0.3 • Тестовый режим\n\n" +
                "Зелёная рамка — найден цветной кандидат. " +
                "Красная — кандидат не найден.\n\n" +
                "Автоматическая покупка не реализована."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(4, 8, 4, 8)
        }
        content.addView(note)

        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val serviceEnabled =
            manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            ).any {
                it.resolveInfo.serviceInfo.packageName == packageName
            }

        val overlayAllowed =
            android.os.Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)

        val enabled = prefs.getBoolean("enabled", false)
        val paused = prefs.getBoolean("paused", false)

        status.text = when {
            !serviceEnabled -> "Служба специальных возможностей выключена"
            paused -> "Сканирование приостановлено"
            enabled -> "Сканирование включено"
            else -> "Служба готова к работе"
        }

        overlayStatus.text = if (overlayAllowed) {
            "Наложение поверх приложений разрешено"
        } else {
            "Необходимо разрешить наложение поверх приложений"
        }
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setPadding(0, 4, 0, 10)
    }

    private fun infoText() = TextView(this).apply {
        textSize = 14f
        setTextColor(Color.rgb(210, 205, 230))
        setPadding(0, 5, 0, 5)
    }

    private fun makeButton(text: String, action: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(91, 65, 155), 12)
            setOnClickListener { action() }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = 8
            layoutParams = params
        }
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun addSpace(layout: LinearLayout, height: Int) {
        layout.addView(
            View(this),
            LinearLayout.LayoutParams(1, height)
        )
    }
}
