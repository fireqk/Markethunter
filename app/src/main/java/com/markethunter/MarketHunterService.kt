package com.markethunter

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.max
import kotlin.math.min

class MarketHunterService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private var lastBackAt = 0L
    private var active = false
    private var captureInProgress = false
    private var lastOcrAt = 0L
    private var ocrInProgress = false

    private var control: OverlayControl? = null
    private var detectionOverlay: DetectionOverlay? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = true

        if (Settings.canDrawOverlays(this)) {
            control = OverlayControl(this) { action ->
                when (action) {
                    "start" -> {
                        getSharedPreferences("mh", MODE_PRIVATE).edit()
                            .putBoolean("enabled", true)
                            .putBoolean("paused", false)
                            .apply()
                        control?.setStatus("СКАНИРОВАНИЕ")
                        detectionOverlay?.show()
                    }
                    "pause" -> {
                        getSharedPreferences("mh", MODE_PRIVATE).edit()
                            .putBoolean("enabled", true)
                            .putBoolean("paused", true)
                            .apply()
                        control?.setStatus("ПАУЗА")
                        detectionOverlay?.hide()
                    }
                    "stop" -> {
                        getSharedPreferences("mh", MODE_PRIVATE).edit()
                            .putBoolean("enabled", false)
                            .putBoolean("paused", false)
                            .apply()
                        control?.setStatus("ОСТАНОВЛЕНО")
                        control?.hide()
                        detectionOverlay?.hide()
                    }
                }
            }

            detectionOverlay = DetectionOverlay(this)
            control?.show()
        }

        scheduleCapture()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }

    override fun onInterrupt() {
        active = false
        detectionOverlay?.hide()
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacksAndMessages(null)
        control?.hide()
        detectionOverlay?.hide()
        recognizer.close()
        super.onDestroy()
    }

    private fun scheduleCapture() {
        handler.postDelayed({
            if (!active) return@postDelayed

            val prefs = getSharedPreferences("mh", MODE_PRIVATE)
            if (prefs.getBoolean("show_overlay_requested", false)) {
                prefs.edit().putBoolean("show_overlay_requested", false).apply()
                if (Settings.canDrawOverlays(this)) {
                    control?.show()
                }
            }

            val enabled = prefs.getBoolean("enabled", false)
            val paused = prefs.getBoolean("paused", false)

            if (enabled && !paused && Build.VERSION.SDK_INT >= 30) {
                if (Settings.canDrawOverlays(this)) {
                    detectionOverlay?.show()
                }
                captureAndAnalyze()
            } else if (!enabled || paused) {
                detectionOverlay?.hide()
            }

            scheduleCapture()
        }, 180L)
    }

    private fun captureAndAnalyze() {
        if (captureInProgress) return
        captureInProgress = true

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                androidx.core.content.ContextCompat.getMainExecutor(this),
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val hardwareBuffer = result.hardwareBuffer
                        val hardwareBitmap = Bitmap.wrapHardwareBuffer(
                            hardwareBuffer,
                            result.colorSpace
                        )
                        hardwareBuffer.close()

                        if (hardwareBitmap == null) {
                            captureInProgress = false
                            return
                        }

                        val bitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        hardwareBitmap.recycle()

                        if (bitmap == null) {
                            captureInProgress = false
                            return
                        }

                        val detections = StickerColorDetector.detect(bitmap)

                        val boxes = detections.map { candidate ->
                            DetectionOverlay.Box(
                                candidate.left.toFloat(),
                                candidate.top.toFloat(),
                                candidate.right.toFloat(),
                                candidate.bottom.toFloat(),
                                candidate.detected
                            )
                        }

                        val rotation = getSystemService(
                            android.hardware.display.DisplayManager::class.java
                        ).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0
                        detectionOverlay?.update(
                            boxes, bitmap.width, bitmap.height, rotation
                        )

                        val found = detections.count { it.detected }
                        Log.i(
                            "MarketHunter",
                            "Проверено строк: ${detections.size}, цветных кандидатов: $found"
                        )

                        val now = System.currentTimeMillis()
                        if (!ocrInProgress && now - lastOcrAt >= 1500L) {
                            lastOcrAt = now
                            ocrInProgress = true
                            try {
                                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                                    .addOnSuccessListener { visionText ->
                                        val buttonBoxes = mutableListOf<DetectionOverlay.Box>()

                                        for (block in visionText.textBlocks) {
                                            for (line in block.lines) {
                                                for (element in line.elements) {
                                                    if (element.text.lowercase().contains("купить")) {
                                                        val textBox = element.boundingBox
                                                            ?: line.boundingBox
                                                            ?: continue

                                                        StickerColorDetector.findBlueButton(
                                                            bitmap, textBox
                                                        )?.let { buttonBoxes.add(it) }
                                                    }
                                                }
                                            }
                                        }

                                        detectionOverlay?.updateButtons(buttonBoxes)
                                        Log.i(
                                            "MarketHunter",
                                            "Найдено кнопок Купить: ${buttonBoxes.size}"
                                        )

                                        val text = visionText.text.lowercase()
                                        Log.d("MarketHunter", "OCR: $text")

                                        val inspectHint = listOf(
                                            "осмотр",
                                            "inspect",
                                            "inspection"
                                        ).any { text.contains(it) }

                                        if (inspectHint) {
                                            tapBackArrow()
                                        }
                                    }
                                    .addOnFailureListener {
                                        Log.w("MarketHunter", "Ошибка распознавания текста", it)
                                    }
                                    .addOnCompleteListener {
                                        bitmap.recycle()
                                        ocrInProgress = false
                                    }
                            } catch (e: Exception) {
                                bitmap.recycle()
                                ocrInProgress = false
                                Log.w("MarketHunter", "Ошибка запуска OCR", e)
                            }
                        } else {
                            bitmap.recycle()
                        }

                        captureInProgress = false
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w("MarketHunter", "Screenshot failed: $errorCode")
                        captureInProgress = false
                    }
                }
            )
        } catch (e: Exception) {
            Log.e("MarketHunter", "Ошибка создания скриншота", e)
            captureInProgress = false
        }
    }

    private fun tapBackArrow() {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 1200L) return

        lastBackAt = now

        val success = performGlobalAction(GLOBAL_ACTION_BACK)
        if (success) {
            Log.i("MarketHunter", "Осмотр закрыт системной командой Назад")
        } else {
            Log.w("MarketHunter", "Не удалось выполнить команду Назад")
        }
    }
}


private object StickerColorDetector {
    data class Candidate(
        val row: Int,
        val pixels: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val detected: Boolean
    )


    fun findBlueButton(
        bitmap: Bitmap,
        textBox: Rect
    ): DetectionOverlay.Box? {
        val w = bitmap.width
        val h = bitmap.height
        val textH = textBox.height().coerceAtLeast(1)

        val left = max(0, textBox.left - textH * 8)
        val right = min(w, textBox.right + textH * 8)
        val top = max(0, textBox.top - textH * 3)
        val bottom = min(h, textBox.bottom + textH * 3)

        val rw = right - left
        val rh = bottom - top
        if (rw <= 0 || rh <= 0) return null

        val mask = BooleanArray(rw * rh)
        val hsv = FloatArray(3)

        for (y in 0 until rh) {
            for (x in 0 until rw) {
                Color.colorToHSV(bitmap.getPixel(left + x, top + y), hsv)
                mask[y * rw + x] =
                    hsv[0] in 185f..255f &&
                    hsv[1] >= 0.25f &&
                    hsv[2] >= 0.25f
            }
        }

        val seen = BooleanArray(mask.size)
        val queue = IntArray(mask.size)

        val centerX = (textBox.centerX() - left)
        val centerY = (textBox.centerY() - top)

        var bestArea = 0
        var bestLeft = 0
        var bestTop = 0
        var bestRight = 0
        var bestBottom = 0

        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue

            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true

            var count = 0
            var minX = rw
            var minY = rh
            var maxX = 0
            var maxY = 0

            while (head < tail) {
                val pos = queue[head++]
                val x = pos % rw
                val y = pos / rw

                count++
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x)
                maxY = max(maxY, y)

                if (x > 0) {
                    val n = pos - 1
                    if (mask[n] && !seen[n]) {
                        seen[n] = true
                        queue[tail++] = n
                    }
                }
                if (x + 1 < rw) {
                    val n = pos + 1
                    if (mask[n] && !seen[n]) {
                        seen[n] = true
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = pos - rw
                    if (mask[n] && !seen[n]) {
                        seen[n] = true
                        queue[tail++] = n
                    }
                }
                if (y + 1 < rh) {
                    val n = pos + rw
                    if (mask[n] && !seen[n]) {
                        seen[n] = true
                        queue[tail++] = n
                    }
                }
            }

            val boxW = maxX - minX + 1
            val boxH = maxY - minY + 1
            val ratio = boxW.toFloat() / boxH.coerceAtLeast(1)

            val containsTextCenter =
                centerX in minX..maxX && centerY in minY..maxY

            val valid = containsTextCenter &&
                boxW >= textBox.width() * 1.4f &&
                boxH >= textBox.height() * 1.3f &&
                ratio in 1.5f..12f

            if (valid && count > bestArea) {
                bestArea = count
                bestLeft = minX
                bestTop = minY
                bestRight = maxX + 1
                bestBottom = maxY + 1
            }
        }

        if (bestArea == 0) return null

        return DetectionOverlay.Box(
            (left + bestLeft).toFloat(),
            (top + bestTop).toFloat(),
            (left + bestRight).toFloat(),
            (top + bestBottom).toFloat(),
            true
        )
    }

    fun detect(bitmap: Bitmap): List<Candidate> {
        val w = bitmap.width
        val h = bitmap.height
        val laneLeft = (w * 0.685f).toInt()
        val laneRight = (w * 0.765f).toInt()
        val firstRowTop = (h * 0.435f).toInt()
        val rowHeight = (h * 0.115f).toInt()
        val results = mutableListOf<Candidate>()
        val hsv = FloatArray(3)

        for (row in 0 until 3) {
            val top = firstRowTop + row * rowHeight
            val bottom = min(h, top + rowHeight)
            val left = max(0, laneLeft)
            val right = min(w, laneRight)
            val rw = right - left
            val rh = bottom - top

            if (top >= h || rw <= 0 || rh <= 0) continue

            val mask = BooleanArray(rw * rh)

            for (yy in 0 until rh) {
                for (xx in 0 until rw) {
                    Color.colorToHSV(bitmap.getPixel(left + xx, top + yy), hsv)
                    mask[yy * rw + xx] =
                        hsv[1] >= 0.43f && hsv[2] >= 0.25f
                }
            }

            val seen = BooleanArray(mask.size)
            val queue = IntArray(mask.size)
            var bestPixels = 0
            var bestLeft = 0
            var bestTop = 0
            var bestRight = 0
            var bestBottom = 0

            for (start in mask.indices) {
                if (!mask[start] || seen[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                seen[start] = true

                var count = 0
                var minX = rw
                var minY = rh
                var maxX = 0
                var maxY = 0

                while (head < tail) {
                    val pos = queue[head++]
                    val x = pos % rw
                    val y = pos / rw

                    count++
                    minX = min(minX, x)
                    minY = min(minY, y)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)

                    if (x > 0) {
                        val n = pos - 1
                        if (mask[n] && !seen[n]) {
                            seen[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (x + 1 < rw) {
                        val n = pos + 1
                        if (mask[n] && !seen[n]) {
                            seen[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (y > 0) {
                        val n = pos - rw
                        if (mask[n] && !seen[n]) {
                            seen[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (y + 1 < rh) {
                        val n = pos + rw
                        if (mask[n] && !seen[n]) {
                            seen[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val boxW = maxX - minX + 1
                val boxH = maxY - minY + 1
                val area = boxW * boxH
                val density = count.toFloat() / area.coerceAtLeast(1)
                val ratio = boxW.toFloat() / boxH.coerceAtLeast(1)

                val minimumBoundingArea = (57 * 51 * 0.70f).toInt()

                val valid = area >= minimumBoundingArea &&
                    boxW in 9..65 &&
                    boxH in 9..55 &&
                    density >= 0.12f &&
                    ratio in 0.35f..2.8f

                if (valid && count > bestPixels) {
                    bestPixels = count
                    bestLeft = minX
                    bestTop = minY
                    bestRight = maxX + 1
                    bestBottom = maxY + 1
                }
            }

            if (bestPixels > 0) {
                val centerX = left + rw / 2
                val centerY = top + rh / 2

                results.add(
                    Candidate(
                        row + 1, bestPixels,
                        centerX - 16, centerY - 14,
                        centerX + 16, centerY + 14,
                        true
                    )
                )
            } else {
                val centerX = left + rw / 2
                val centerY = top + rh / 2

                results.add(
                    Candidate(
                        row + 1, 0,
                        centerX - 16, centerY - 14,
                        centerX + 16, centerY + 14,
                        false
                    )
                )
            }
        }
        return results
    }
}
