package com.markethunter

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.graphics.Color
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
        }, 700L)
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

                        detectionOverlay?.update(boxes)

                        val found = detections.count { it.detected }
                        Log.i(
                            "MarketHunter",
                            "Проверено строк: ${detections.size}, цветных кандидатов: $found"
                        )

                        recognizer.process(InputImage.fromBitmap(bitmap, 0))
                            .addOnSuccessListener { visionText ->
                                val text = visionText.text.lowercase()
                                val inspectHint = listOf(
                                    "коллекция",
                                    "collection",
                                    "rare",
                                    "эпический",
                                    "epic"
                                ).any { text.contains(it) }

                                if (inspectHint) {
                                    tapBackArrow(bitmap.width, bitmap.height)
                                }
                            }
                            .addOnFailureListener {
                                Log.w("MarketHunter", "Ошибка распознавания текста", it)
                            }
                            .addOnCompleteListener {
                                bitmap.recycle()
                                captureInProgress = false
                            }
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

    private fun tapBackArrow(width: Int, height: Int) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 1200L) return

        lastBackAt = now

        val x = (width * 0.073f).toInt()
        val y = (height * 0.085f).toInt()
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()

        dispatchGesture(gesture, null, null)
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

    fun detect(bitmap: Bitmap): List<Candidate> {
        val w = bitmap.width
        val h = bitmap.height

        val laneLeft = (w * 0.685f).toInt()
        val laneRight = (w * 0.765f).toInt()
        val firstRowTop = (h * 0.435f).toInt()
        val rowHeight = (h * 0.115f).toInt()

        val results = mutableListOf<Candidate>()

        for (row in 0 until 5) {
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
                    val color = bitmap.getPixel(left + xx, top + yy)
                    val hsv = FloatArray(3)
                    Color.colorToHSV(color, hsv)
                    mask[yy * rw + xx] = hsv[1] > 0.34f && hsv[2] > 0.30f
                }
            }

            val seen = BooleanArray(mask.size)
            var bestPixels = 0

            for (start in mask.indices) {
                if (!mask[start] || seen[start]) continue

                val queue = ArrayDeque<Int>()
                queue.add(start)
                seen[start] = true

                var count = 0
                var minX = rw
                var minY = rh
                var maxX = 0
                var maxY = 0

                while (queue.isNotEmpty()) {
                    val p = queue.removeFirst()
                    val x = p % rw
                    val y = p / rw

                    count++
                    minX = min(minX, x)
                    minY = min(minY, y)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)

                    val neighbors = intArrayOf(
                        if (x > 0) p - 1 else -1,
                        if (x + 1 < rw) p + 1 else -1,
                        if (y > 0) p - rw else -1,
                        if (y + 1 < rh) p + rw else -1
                    )

                    for (n in neighbors) {
                        if (n >= 0 && mask[n] && !seen[n]) {
                            seen[n] = true
                            queue.add(n)
                        }
                    }
                }

                val boxW = maxX - minX + 1
                val boxH = maxY - minY + 1
                val compact = boxW in 7..70 && boxH in 7..64

                if (count >= 18 && compact && count > bestPixels) {
                    bestPixels = count
                }
            }

            results.add(
                Candidate(
                    row + 1,
                    bestPixels,
                    left,
                    top,
                    right,
                    bottom,
                    bestPixels > 0
                )
            )
        }

        return results
    }
}
