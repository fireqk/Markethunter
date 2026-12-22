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
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.max
import kotlin.math.min

/**
 * Market Hunter prototype.
 *
 * Current safe scope:
 * - OCR hint for the item-inspection screen and a guarded Back tap.
 * - Color-contrast scan in a calibrated sticker-icon lane on visible market rows.
 * - Detection results are logged only. No purchase taps are performed.
 *
 * The initial calibration is based on the user's 1536x674 landscape screenshots.
 * It must be validated on the target phone before enabling any consequential action.
 */
class MarketHunterService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private var lastBackAt = 0L
    private var active = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = true
        scheduleCapture()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }

    override fun onInterrupt() { active = false }

    override fun onDestroy() {
        active = false
        recognizer.close()
        super.onDestroy()
    }

    private fun scheduleCapture() {
        handler.postDelayed({
            if (!active) return@postDelayed
            val enabled = getSharedPreferences("mh", MODE_PRIVATE).getBoolean("enabled", false)
            if (enabled && Build.VERSION.SDK_INT >= 30) captureAndAnalyze()
            scheduleCapture()
        }, 1200L)
    }

    private fun captureAndAnalyze() {
        takeScreenshot(Display.DEFAULT_DISPLAY, androidx.core.content.ContextCompat.getMainExecutor(this), object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hw = result.hardwareBuffer
                val hardwareBitmap = Bitmap.wrapHardwareBuffer(hw, result.colorSpace)
                hw.close()
                if (hardwareBitmap == null) return
                val bitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                hardwareBitmap.recycle()

                val detections = StickerColorDetector.detect(bitmap)
                if (detections.isNotEmpty()) {
                    Log.i("MarketHunter", "Color candidates in visible rows: ${detections.joinToString()}")
                }

                val image = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val text = visionText.text.lowercase()
                        val inspectHint = listOf("коллекция", "collection", "rare", "эпический", "epic")
                            .any { text.contains(it) }
                        if (inspectHint) tapBackArrow(bitmap.width, bitmap.height)
                    }
                    .addOnCompleteListener { bitmap.recycle() }
            }

            override fun onFailure(errorCode: Int) {
                Log.w("MarketHunter", "Screenshot failed: $errorCode")
            }
        })
    }

    private fun tapBackArrow(width: Int, height: Int) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 2500L) return
        lastBackAt = now
        // Calibrated to the supplied landscape inspection screenshot.
        val x = (width * 0.073f).toInt()
        val y = (height * 0.085f).toInt()
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        dispatchGesture(gesture, null, null)
    }
}

/**
 * Detects saturated, compact color components in the sticker lane of each visible
 * offer row. It deliberately does not trigger purchases; output is diagnostic only.
 */
private object StickerColorDetector {
    data class Candidate(val row: Int, val pixels: Int, val bounds: String)

    fun detect(bitmap: Bitmap): List<Candidate> {
        val w = bitmap.width
        val h = bitmap.height
        // Reference screenshots: market list begins at ~43.5% screen height.
        // Sticker icons sit between item name and price, around 72% screen width.
        val laneLeft = (w * 0.685f).toInt()
        val laneRight = (w * 0.765f).toInt()
        val firstRowTop = (h * 0.435f).toInt()
        val rowHeight = (h * 0.115f).toInt()
        val results = mutableListOf<Candidate>()

        for (row in 0 until 5) {
            val top = firstRowTop + row * rowHeight
            val bottom = min(h, top + rowHeight)
            if (top >= h || bottom <= top) continue
            val left = max(0, laneLeft)
            val right = min(w, laneRight)
            val rw = right - left
            val rh = bottom - top
            if (rw <= 0 || rh <= 0) continue

            // Build a binary mask of colorful pixels. Low saturation pixels are
            // treated as the purple/blue UI background and ignored.
            val mask = BooleanArray(rw * rh)
            for (yy in 0 until rh) {
                for (xx in 0 until rw) {
                    val c = bitmap.getPixel(left + xx, top + yy)
                    val hsv = FloatArray(3)
                    Color.colorToHSV(c, hsv)
                    mask[yy * rw + xx] = hsv[1] > 0.34f && hsv[2] > 0.30f
                }
            }

            // Connected components; compact sticker icons are expected to be
            // materially larger than isolated particles but smaller than text.
            val seen = BooleanArray(mask.size)
            var bestPixels = 0
            var bestBox = ""
            for (start in mask.indices) {
                if (!mask[start] || seen[start]) continue
                val queue = ArrayDeque<Int>()
                queue.add(start)
                seen[start] = true
                var count = 0
                var minX = rw; var minY = rh; var maxX = 0; var maxY = 0
                while (queue.isNotEmpty()) {
                    val p = queue.removeFirst()
                    val x = p % rw
                    val y = p / rw
                    count++
                    minX = min(minX, x); minY = min(minY, y)
                    maxX = max(maxX, x); maxY = max(maxY, y)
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
                    bestBox = "x=${left + minX},y=${top + minY},w=$boxW,h=$boxH"
                }
            }
            if (bestPixels > 0) results.add(Candidate(row + 1, bestPixels, bestBox))
        }
        return results
    }
}
