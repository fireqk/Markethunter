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
import android.os.SystemClock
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
    private var lastDetectionFinishedAt = 0L
    private var lastOcrAt = 0L
    private var ocrInProgress = false
    private var purchaseGestureSent = false
    private var noDetectionSince = 0L
    private var greenAfterPurchaseSince = 0L
    private var lastRefreshAt = 0L
    private var refreshInProgress = false
    private var purchaseInProgress = false
    private var errorDialogHandled = false
    private var errorButtonAbsentFrames = 0
    private var inspectExitHandled = false
    private var inspectExitAbsentFrames = 0
    private var screenshotWidth = 0
    private var screenshotHeight = 0
    private var displayWidth = 0
    private var displayHeight = 0

    private fun tapAt(
        x: Float,
        y: Float,
        durationMs: Long = 150L,
        afterCompleted: (() -> Unit)? = null,
        afterCancelled: (() -> Unit)? = null
    ): Boolean {
        val gesturePoint = detectionOverlay?.mapPointToOverlay(x, y)
        if (gesturePoint == null) {
            Log.w("MarketHunter", "Не удалось преобразовать координаты нажатия")
            afterCancelled?.invoke()
            return false
        }

        val gestureX = gesturePoint.first
        val gestureY = gesturePoint.second

        val path = Path().apply {
            moveTo(gestureX, gestureY)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()

        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                detectionOverlay?.updateTargetPoint(null, null)
                Log.i("MarketHunter", "Нажатие выполнено: X=${x.toInt()}, Y=${y.toInt()}")
                afterCompleted?.invoke()
            }

            override fun onCancelled(gestureDescription: GestureDescription) {
                detectionOverlay?.updateTargetPoint(null, null)
                Log.w("MarketHunter", "Нажатие отменено")
                afterCancelled?.invoke()
            }
        }

        detectionOverlay?.updateTargetPoint(x, y)
        val accepted = dispatchGesture(gesture, callback, handler)

        if (!accepted) {
            detectionOverlay?.updateTargetPoint(null, null)
            afterCancelled?.invoke()
        }

        Log.i(
            "MarketHunter",
            "Нажатие ${if (accepted) "отправлено" else "отклонено"}: X=${x.toInt()}, Y=${y.toInt()}"
        )
        return accepted
    }

    private var control: OverlayControl? = null
    private var detectionOverlay: DetectionOverlay? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = true

        if (Settings.canDrawOverlays(this)) {
            control = OverlayControl(this) { action ->
                when (action) {
                    "start" -> {
                        detectionOverlay?.setBoxesVisible(true)
                        getSharedPreferences("mh", MODE_PRIVATE).edit()
                            .putBoolean("enabled", true)
                            .putBoolean("paused", false)
                            .apply()
                        control?.setStatus("СКАНИРОВАНИЕ")
                        detectionOverlay?.show()
                    }
                    "pause" -> {
                        detectionOverlay?.setBoxesVisible(true)
                        refreshInProgress = false
                        purchaseInProgress = false
                        greenAfterPurchaseSince = 0L
                        purchaseGestureSent = false
                        getSharedPreferences("mh", MODE_PRIVATE).edit()
                            .putBoolean("enabled", true)
                            .putBoolean("paused", true)
                            .apply()
                        control?.setStatus("ПАУЗА")
                        detectionOverlay?.hide()
                    }
                    "stop" -> {
                        detectionOverlay?.setBoxesVisible(true)
                        refreshInProgress = false
                        purchaseInProgress = false
                        greenAfterPurchaseSince = 0L
                        purchaseGestureSent = false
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
        }, 30L)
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

                        if (refreshInProgress) {
                            bitmap.recycle()
                            captureInProgress = false
                            return
                        }

                        val metrics = resources.displayMetrics
                        screenshotWidth = bitmap.width
                        screenshotHeight = bitmap.height
                        displayWidth = metrics.widthPixels
                        displayHeight = metrics.heightPixels
                        Log.i(
                            "MarketHunter",
                            "Размеры: screenshot=${bitmap.width}x${bitmap.height}, display=${metrics.widthPixels}x${metrics.heightPixels}, rotation=${getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation}"
                        )

                        val detectStart = SystemClock.elapsedRealtime()
                        val frameInterval = if (lastDetectionFinishedAt == 0L) {
                            -1L
                        } else {
                            detectStart - lastDetectionFinishedAt
                        }

                        val detections = StickerColorDetector.detect(bitmap)
                        val detectTime = SystemClock.elapsedRealtime() - detectStart
                        lastDetectionFinishedAt = SystemClock.elapsedRealtime()

                        Log.i(
                            "MarketHunter",
                            "Производительность: анализ=${detectTime} мс, интервал=${frameInterval} мс"
                        )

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

                        // Выбираем самую верхнюю зелёную рамку.
                        val target = detections.firstOrNull { it.detected }
                        val detectionNow = System.currentTimeMillis()

                        val lowerForInspect = detections.firstOrNull { it.row == 3 }
                        val inspectExitX =
                            lowerForInspect?.let { it.left - 1670f } ?: -1f
                        val inspectExitY = lowerForInspect?.let {
                            (it.top + it.bottom) / 2f + 195f
                        } ?: -1f
                        val inspectTapX = inspectExitX
                        val inspectTapY = inspectExitY - 895f

                        val inspectExitVisible = lowerForInspect != null &&
                            StickerColorDetector.hasBlueButtonColor(
                                bitmap, inspectExitX, inspectExitY
                            )

                        if (inspectExitVisible) {
                            inspectExitAbsentFrames = 0
                        } else {
                            inspectExitAbsentFrames++
                            if (inspectExitAbsentFrames >= 5) {
                                inspectExitHandled = false
                            }
                        }

                        val lowerForError = detections.firstOrNull { it.row == 3 }
                        val errorOkX = lowerForError?.let { it.left - 510f } ?: -1f
                        val errorOkY = lowerForError?.let {
                            (it.top + it.bottom) / 2f
                        } ?: -1f
                        val errorTapX = errorOkX
                        val errorTapY = errorOkY - 60f

                        val errorButtonVisible = lowerForError != null &&
                            StickerColorDetector.hasBlueButtonColor(
                                bitmap, errorOkX, errorOkY
                            )

                        detectionOverlay?.updateActionMarkers(
                            inspectExitX.takeIf { it >= 0f },
                            inspectExitY.takeIf { it >= 0f },
                            inspectTapX.takeIf { it >= 0f },
                            inspectTapY.takeIf { it >= 0f },
                            errorTapX.takeIf { it >= 0f },
                            errorTapY.takeIf { it >= 0f },
                            inspectExitVisible,
                            errorButtonVisible
                        )

                        if (errorButtonVisible) {
                            errorButtonAbsentFrames = 0
                        } else {
                            errorButtonAbsentFrames++
                            if (errorButtonAbsentFrames >= 5) {
                                errorDialogHandled = false
                            }
                        }

                        if (inspectExitVisible) {
                            if (!inspectExitHandled &&
                                !purchaseInProgress &&
                                !refreshInProgress &&
                                inspectTapX >= 0f && inspectTapX < bitmap.width &&
                                inspectTapY >= 0f && inspectTapY < bitmap.height
                            ) {
                                inspectExitHandled = true
                                Log.i(
                                    "MarketHunter",
                                    "Выход из осмотра: X=${inspectTapX.toInt()}, Y=${inspectTapY.toInt()}"
                                )
                                if (!tapAt(
                                    inspectTapX,
                                    inspectTapY,
                                    afterCancelled = { inspectExitHandled = false }
                                )) {
                                    inspectExitHandled = false
                                }
                            }
                        } else if (errorButtonVisible) {
                            if (!errorDialogHandled &&
                                !purchaseInProgress &&
                                !refreshInProgress &&
                                errorTapX >= 0f && errorTapX < bitmap.width &&
                                errorTapY >= 0f && errorTapY < bitmap.height
                            ) {
                                errorDialogHandled = true
                                greenAfterPurchaseSince = 0L
                                Log.i(
                                    "MarketHunter",
                                    "Окно ошибки: нажатие ОК X=${errorTapX.toInt()}, Y=${errorTapY.toInt()}"
                                )
                                tapAt(errorTapX, errorTapY)
                            }
                        } else if (target == null) {
                            greenAfterPurchaseSince = 0L
                            if (noDetectionSince == 0L) {
                                noDetectionSince = detectionNow
                            }

                            if (detectionNow - noDetectionSince >= 1200L) {
                                purchaseGestureSent = false
                            }

                            if (detectionNow - noDetectionSince >= 5000L) {
                                Log.i(
                                    "MarketHunter",
                                    "REFRESH CHECK: ожидание=${detectionNow - noDetectionSince}мс, purchase=$purchaseInProgress, refresh=$refreshInProgress, upper=${detections.firstOrNull { it.row == 1 } != null}, интервал=${detectionNow - lastRefreshAt}мс"
                                )
                                // Автообновление предложений каждые 3 секунды.
                                val upper = detections.firstOrNull { it.row == 1 }

                                if (!purchaseInProgress &&
                                    !refreshInProgress &&
                                    upper != null &&
                                    detectionNow - lastRefreshAt >= 5000L
                                ) {
                                    val upperCenterX =
                                        (upper.left + upper.right) / 2f
                                    val upperCenterY =
                                        (upper.top + upper.bottom) / 2f

                                    val refreshX = upperCenterX - 67f - 1045f
                                    val refreshY = upperCenterY - 15f - 105f

                                    if (refreshX >= 0f && refreshX < bitmap.width &&
                                        refreshY >= 0f && refreshY < bitmap.height
                                    ) {
                                        lastRefreshAt = detectionNow
                                        refreshInProgress = true

                                        Log.i(
                                            "MarketHunter",
                                            "Обновление предложений: X=${refreshX.toInt()}, Y=${refreshY.toInt()}"
                                        )


                                        detectionOverlay?.setBoxesVisible(false)
                                        tapAt(
                                            refreshX,
                                            refreshY,
                                            durationMs = 200L,
                                            afterCompleted = {
                                                handler.postDelayed({
                                                    if (!purchaseInProgress) {
                                                        tapAt(
                                                            refreshX,
                                                            refreshY,
                                                            durationMs = 200L,
                                                            afterCompleted = {
                                                                handler.postDelayed({
                                                                    detectionOverlay?.setBoxesVisible(true)
                                                                    refreshInProgress = false
                                                                }, 50L)
                                                            },
                                                            afterCancelled = {
                                                                detectionOverlay?.setBoxesVisible(true)
                                                                refreshInProgress = false
                                                            }
                                                        )
                                                    } else {
                                                        detectionOverlay?.setBoxesVisible(true)
                                                        refreshInProgress = false
                                                    }
                                                }, 200L)
                                            },
                                            afterCancelled = {
                                                detectionOverlay?.setBoxesVisible(true)
                                                refreshInProgress = false
                                            }
                                        )
                                    } else {
                                        Log.w(
                                            "MarketHunter",
                                            "Точка обновления за пределами экрана"
                                        )
                                    }
                                }
                            }
                        } else {
                            noDetectionSince = 0L

                            val centerX = (target.left + target.right) / 2f
                            val centerY = (target.top + target.bottom) / 2f

                            // 400 пикселей вправо от видимого края рамки.
                            val targetX = centerX - 10f + 400f
                            val targetY = centerY - 15f

                            if (targetX >= 0f && targetX < bitmap.width &&
                                targetY >= 0f && targetY < bitmap.height
                            ) {

                                Log.i(
                                    "MarketHunter",
                                    "Цель: строка ${target.row}, X=${targetX.toInt()}, Y=${targetY.toInt()}"
                                )

                                if (
                                    purchaseGestureSent &&
                                    !purchaseInProgress &&
                                    !refreshInProgress &&
                                    greenAfterPurchaseSince != 0L &&
                                    detectionNow - greenAfterPurchaseSince >= 1000L
                                ) {
                                    val upper = detections.firstOrNull { it.row == 1 }
                                    if (upper != null) {
                                        val upperCenterX =
                                            (upper.left + upper.right) / 2f
                                        val upperCenterY =
                                            (upper.top + upper.bottom) / 2f
                                        val refreshX = upperCenterX - 67f - 1045f
                                        val refreshY = upperCenterY - 15f - 105f

                                        if (refreshX >= 0f && refreshX < bitmap.width &&
                                            refreshY >= 0f && refreshY < bitmap.height
                                        ) {
                                            greenAfterPurchaseSince = 0L
                                            lastRefreshAt = detectionNow
                                            refreshInProgress = true
                                            detectionOverlay?.setBoxesVisible(false)

                                            tapAt(
                                                refreshX,
                                                refreshY,
                                                durationMs = 200L,
                                                afterCompleted = {
                                                    handler.postDelayed({
                                                        if (!purchaseInProgress) {
                                                            tapAt(
                                                                refreshX,
                                                                refreshY,
                                                                durationMs = 200L,
                                                                afterCompleted = {
                                                                handler.postDelayed({
                                                                    detectionOverlay?.setBoxesVisible(true)
                                                                    refreshInProgress = false
                                                                }, 50L)
                                                            },
                                                                afterCancelled = {
                                                                    detectionOverlay?.setBoxesVisible(true)
                                                                    refreshInProgress = false
                                                                    greenAfterPurchaseSince =
                                                                        System.currentTimeMillis()
                                                                }
                                                            )
                                                        } else {
                                                            detectionOverlay?.setBoxesVisible(true)
                                                            refreshInProgress = false
                                                        }
                                                    }, 200L)
                                                },
                                                afterCancelled = {
                                                    detectionOverlay?.setBoxesVisible(true)
                                                    refreshInProgress = false
                                                    greenAfterPurchaseSince =
                                                        System.currentTimeMillis()
                                                }
                                            )
                                        }
                                    }
                                }

                                if (!purchaseGestureSent) {
                                    purchaseInProgress = true
                                    purchaseGestureSent = tapAt(
                                        targetX,
                                        targetY,
                                        afterCompleted = {
                                            val lower = detections.firstOrNull {
                                                it.row == 3
                                            }

                                            if (lower != null) {
                                                val lowerCenterX =
                                                    (lower.left + lower.right) / 2f
                                                val lowerCenterY =
                                                    (lower.top + lower.bottom) / 2f

                                                val confirmX =
                                                    lowerCenterX - 67f - 500f
                                                val confirmY =
                                                    lowerCenterY - 15f + 50f

                                                if (confirmX >= 0f &&
                                                    confirmX < bitmap.width &&
                                                    confirmY >= 0f &&
                                                    confirmY < bitmap.height
                                                ) {
                                                    Log.i(
                                                        "MarketHunter",
                                                        "Подтверждение: X=${confirmX.toInt()}, Y=${confirmY.toInt()}"
                                                    )

                                                    handler.postDelayed({
                                                        tapAt(
                                                            confirmX,
                                                            confirmY,
                                                            afterCompleted = {
                                                                purchaseInProgress = false
                                                                greenAfterPurchaseSince =
                                                                    System.currentTimeMillis()
                                                            },
                                                            afterCancelled = {
                                                                purchaseInProgress = false
                                                            }
                                                        )
                                                    }, 20L)
                                                } else {
                                                    Log.w(
                                                        "MarketHunter",
                                                        "Точка подтверждения за пределами экрана"
                                                    )
                                                    purchaseInProgress = false
                                                }
                                            } else {
                                                Log.w(
                                                    "MarketHunter",
                                                    "Нижняя рамка не найдена"
                                                )
                                                purchaseInProgress = false
                                            }
                                        },
                                        afterCancelled = {
                                            purchaseInProgress = false
                                        }
                                    )
                                }
                            } else {
                                Log.w("MarketHunter", "Цель за пределами экрана")
                                purchaseInProgress = false
                            }
                        }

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
                                        val text = visionText.text.lowercase()
                                        Log.d("MarketHunter", "OCR: $text")

                                        val inspectHint = listOf(
                                            "осмотр",
                                            "inspect",
                                            "inspection"
                                        ).any { text.contains(it) }

                                        if (inspectHint &&
                                            !refreshInProgress &&
                                            !purchaseInProgress
                                        ) {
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

    fun hasBlueButtonColor(
        bitmap: Bitmap,
        x: Float,
        y: Float,
        radius: Int = 24
    ): Boolean {
        val centerX = x.toInt()
        val centerY = y.toInt()

        val radiusSquared = radius * radius

        for (py in (centerY - radius)..(centerY + radius)) {
            for (px in (centerX - radius)..(centerX + radius)) {
                val dx = px - centerX
                val dy = py - centerY

                if (dx * dx + dy * dy > radiusSquared) continue

                if (px !in 0 until bitmap.width ||
                    py !in 0 until bitmap.height
                ) continue

                val color = bitmap.getPixel(px, py)
                if (Color.red(color) in 97..167 &&
                    Color.green(color) in 121..191 &&
                    Color.blue(color) in 168..238
                ) return true
            }
        }
        return false
    }

    fun detect(bitmap: Bitmap): List<Candidate> {
        val w = bitmap.width
        val h = bitmap.height

        val laneLeft = (w * 0.685f).toInt()
        val laneRight = (w * 0.765f).toInt()
        val firstRowTop = (h * 0.435f).toInt()
        val rowHeight = (h * 0.115f).toInt()

        val results = mutableListOf<Candidate>()

        // Эталонный цвет фона наклейки: #2D254E
        val targetR = 0x2D
        val targetG = 0x25
        val targetB = 0x4E
        val toleranceSquared = 35 * 35

        for (row in 0 until 3) {
            val top = firstRowTop + row * rowHeight
            val left = max(0, laneLeft)
            val right = min(w, laneRight)
            val bottom = min(h, top + rowHeight)

            if (top >= h || right <= left || bottom <= top) continue

            val centerX = left + (right - left) / 2f
            val centerY = top + (bottom - top) / 2f

            // Точная область, совпадающая с видимой рамкой.
            val frameLeft = (centerX - 67f).toInt()
            val frameTop = (centerY - 40.5f).toInt()
            val frameRight = (centerX - 10f).toInt()
            val frameBottom = frameTop + 51

            val sampleLeft = max(0, frameLeft)
            val sampleTop = max(0, frameTop)
            val sampleRight = min(w, frameRight)
            val sampleBottom = min(h, frameBottom)

            var backgroundPixels = 0
            var totalPixels = 0

            for (y in sampleTop until sampleBottom) {
                for (x in sampleLeft until sampleRight) {
                    val color = bitmap.getPixel(x, y)

                    val dr = Color.red(color) - targetR
                    val dg = Color.green(color) - targetG
                    val db = Color.blue(color) - targetB

                    val distanceSquared =
                        dr * dr + dg * dg + db * db

                    if (distanceSquared <= toleranceSquared) {
                        backgroundPixels++
                    }

                    totalPixels++
                }
            }

            val backgroundPercent =
                if (totalPixels > 0) {
                    backgroundPixels.toFloat() / totalPixels
                } else {
                    1f
                }

            val detected = backgroundPercent < 0.85f

            Log.d(
                "MarketHunter",
                "Рамка ${row + 1}: фон ${(backgroundPercent * 100).toInt()}%, detected=$detected"
            )

            results.add(
                Candidate(
                    row + 1,
                    backgroundPixels,
                    (centerX - 16).toInt(),
                    (centerY - 14).toInt(),
                    (centerX + 16).toInt(),
                    (centerY + 14).toInt(),
                    detected
                )
            )
        }

        return results
    }

}
