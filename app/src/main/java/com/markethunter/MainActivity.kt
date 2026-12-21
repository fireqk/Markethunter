package com.markethunter

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 36)
            setBackgroundColor(0xFF17152B.toInt())
        }
        fun label(text: String, size: Float = 16f) = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 12, 0, 12)
        }
        layout.addView(label("MARKET HUNTER", 26f))
        layout.addView(label("Помощник для рынка Standoff 2"))
        status = label("Статус: ожидание разрешения")
        layout.addView(status)
        val permission = Button(this).apply {
            text = "Открыть настройки специальных возможностей"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        layout.addView(permission)
        val start = Button(this).apply {
            text = "Включить помощник"
            setOnClickListener {
                getSharedPreferences("mh", MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
                refreshStatus()
            }
        }
        layout.addView(start)
        val stop = Button(this).apply {
            text = "Остановить"
            setOnClickListener {
                getSharedPreferences("mh", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                refreshStatus()
            }
        }
        layout.addView(stop)
        layout.addView(label("Версия 0.1.0 — тестовый каркас. Автопокупка пока не активна."))
        setContentView(layout)
        refreshStatus()
    }

    override fun onResume() { super.onResume(); refreshStatus() }

    private fun refreshStatus() {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
        val running = getSharedPreferences("mh", MODE_PRIVATE).getBoolean("enabled", false)
        status.text = when {
            !enabled -> "Статус: включи службу специальных возможностей"
            running -> "Статус: помощник включён (тестовый режим)"
            else -> "Статус: готов, нажми «Включить помощник»"
        }
    }
}
