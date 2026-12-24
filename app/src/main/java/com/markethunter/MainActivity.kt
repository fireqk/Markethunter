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
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.rgb(20, 18, 15),
                    Color.rgb(5, 5, 5),
                    Color.rgb(13, 11, 9)
                )
            )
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

        content.addView(makeButton("1.  Включить специальные возможности", gold) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        content.addView(makeButton("2.  Разрешить отображение поверх окон", gold) {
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
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(125, 65, 53, 35),
                Color.argb(85, 20, 19, 17),
                Color.argb(110, 45, 37, 26)
            )
        ).apply {
            cornerRadius = 20f
            setStroke(1, Color.argb(155, 181, 138, 69))
        }
        elevation = 5f
    }

    private fun makeButton(
        text: String,
        accent: Int,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent == gold) lightGold else accent)
            gravity = Gravity.CENTER
            maxLines = 2
            minHeight = 62
            includeFontPadding = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.argb(105, 95, 76, 48),
                    Color.argb(75, 24, 23, 21)
                )
            ).apply {
                cornerRadius = 16f
                setStroke(1, Color.argb(175, Color.red(accent), Color.green(accent), Color.blue(accent)))
            }
            stateListAnimator = null
            setOnClickListener { action() }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                62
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
