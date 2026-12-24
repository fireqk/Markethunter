package com.markethunter

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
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

    private val gold = Color.rgb(214, 177, 106)
    private val lightGold = Color.rgb(240, 212, 154)
    private val muted = Color.rgb(177, 170, 157)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 26, 20, 20)
            background = PremiumTextureDrawable()
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12, 0, 26)
        }

        val logo = TextView(this).apply {
            text = "MH"
            textSize = 20f
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(lightGold)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(35, 214, 177, 106))
                setStroke(2, gold)
            }
        }
        header.addView(logo, LinearLayout.LayoutParams(78, 78))

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 0, 0, 0)
        }

        brand.addView(TextView(this).apply {
            text = "MARKET"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(lightGold)
            letterSpacing = 0.08f
        })
        brand.addView(TextView(this).apply {
            text = "HUNTER"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(gold)
            letterSpacing = 0.08f
        })
        brand.addView(TextView(this).apply {
            text = "PREMIUM EDITION"
            textSize = 10f
            letterSpacing = 0.25f
            setTextColor(muted)
            setPadding(0, 5, 0, 0)
        })
        header.addView(brand)
        content.addView(header)

        val statusCard = glassCard()
        statusCard.addView(sectionTitle("СОСТОЯНИЕ"))
        status = infoText()
        statusCard.addView(status)
        overlayStatus = infoText()
        statusCard.addView(overlayStatus)
        content.addView(statusCard)

        addSpace(content, 22)
        content.addView(sectionTitle("РАЗРЕШЕНИЯ"))

        content.addView(permissionButton("1. Включить службу доступа") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        content.addView(permissionButton("2. Разрешить наложение окон") {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        })

        addSpace(content, 22)
        content.addView(sectionTitle("УПРАВЛЕНИЕ"))

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        row1.addView(
            makeButton("▶  Показать панель", gold) {
                prefs.edit().putBoolean("show_overlay_requested", true).apply()
                refreshStatus()
            },
            weightedParams()
        )
        row1.addView(
            makeButton("▶  СТАРТ", gold) {
                prefs.edit()
                    .putBoolean("enabled", true)
                    .putBoolean("paused", false)
                    .apply()
                refreshStatus()
            },
            weightedParams()
        )
        content.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        row2.addView(
            makeButton("Ⅱ  ПАУЗА", gold) {
                prefs.edit()
                    .putBoolean("enabled", true)
                    .putBoolean("paused", true)
                    .apply()
                refreshStatus()
            },
            weightedParams()
        )
        row2.addView(
            makeButton("■  СТОП", Color.rgb(190, 105, 88)) {
                prefs.edit()
                    .putBoolean("enabled", false)
                    .putBoolean("paused", false)
                    .putBoolean("stop_requested", true)
                    .putBoolean("show_overlay_requested", false)
                    .apply()
                refreshStatus()
            },
            weightedParams()
        )
        content.addView(row2)

        addSpace(content, 20)

        val note = glassCard()
        note.addView(TextView(this).apply {
            text = "ИНФОРМАЦИЯ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setTextColor(gold)
        })
        note.addView(TextView(this).apply {
            text = "Зелёная рамка — найден цветной кандидат.\n" +
                "Красная — кандидат не найден."
            textSize = 13f
            setTextColor(muted)
            setPadding(0, 10, 0, 0)
        })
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
            !serviceEnabled -> "Служба специальных возможностей: выключена"
            paused -> "Сканирование приостановлено"
            enabled -> "Сканирование включено"
            else -> "Служба готова к работе"
        }

        status.setTextColor(
            if (serviceEnabled) lightGold else Color.rgb(190, 105, 88)
        )

        overlayStatus.text = if (overlayAllowed) {
            "Наложение поверх приложений: разрешено"
        } else {
            "Необходимо разрешить наложение поверх приложений"
        }
        overlayStatus.setTextColor(if (overlayAllowed) muted else gold)
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.12f
        setTextColor(gold)
        setPadding(2, 4, 2, 12)
    }

    private fun infoText() = TextView(this).apply {
        textSize = 14f
        setTextColor(lightGold)
        setPadding(2, 8, 2, 8)
    }

    private fun glassCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 14, 16, 14)
        background = PremiumTextureDrawable(radius = 20f)
        elevation = 5f
    }

    private fun permissionButton(
        text: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(lightGold)
            gravity = Gravity.CENTER
            maxLines = 2
            includeFontPadding = true
            setPadding(12, 12, 12, 12)
            background = PremiumTextureDrawable(
                radius = 16f,
                redAccent = false
            )
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                76
            ).apply {
                bottomMargin = 9
            }
        }
    }

    private fun makeButton(
        text: String,
        accent: Int,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            backgroundTintList = null
            setTextColor(if (accent == gold) lightGold else accent)
            gravity = Gravity.CENTER
            maxLines = 2
            minHeight = 62
            includeFontPadding = true
            background = PremiumTextureDrawable(
                radius = 16f,
                redAccent = accent != gold
            )
            stateListAnimator = null
            setOnClickListener { action() }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                76
            )
            params.bottomMargin = 9
            layoutParams = params
        }
    }

    private fun weightedParams() =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 5
            marginStart = 5
        }

    private fun addSpace(layout: LinearLayout, height: Int) {
        layout.addView(
            View(this),
            LinearLayout.LayoutParams(1, height)
        )
    }
}
