
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class FishingAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: FishingAccessibilityService? = null
            private set
    }

    private var isHolding = false
    private var gesturePending = false
    private var releaseRequested = false

    private var currentStroke:
        GestureDescription.StrokeDescription? = null

    private var touchX = 0f
    private var touchY = 0f

    private var detectionOverlay: DetectionOverlayController? = null

    private fun holdSegmentDurationMs(): Long {
        return getSharedPreferences("fishing_detection", MODE_PRIVATE)
            .getInt("hold_segment_ms", 100)
            .coerceIn(50, 500)
            .toLong()
    }

    val isGestureActive: Boolean
        get() = isHolding || gesturePending

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        detectionOverlay = DetectionOverlayController(this)
        detectionOverlay?.show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
        releaseScreen()
    }

    fun showAutoWaitingStatus(message: String) {
        detectionOverlay?.setAutoWaitingStatus(message)
    }

    // เริ่มกดค้าง
    fun holdScreen(x: Float, y: Float): Boolean {
        if (isHolding || gesturePending) return isHolding

        touchX = x
        touchY = y

        val path = Path().apply {
            moveTo(x, y)
        }

        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            holdSegmentDurationMs(),
            true
        )

        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        gesturePending = true

        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {

                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    gesturePending = false

                    if (releaseRequested || !isHolding) {
                        releaseRequested = false
                        releaseStroke()
                    } else {
                        continueHoldingStroke()
                    }
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    resetState()
                }
            },
            null
        )

        if (accepted) {
            currentStroke = stroke
            isHolding = true
            detectionOverlay?.setAutoPressing(true)
            return true
        } else {
            resetState()
            return false
        }
    }

    // ต่อช่วงกดค้างทีละ 100 ms เพื่อไม่ให้ Stroke เดิมหมดอายุระหว่างถือ
    private fun continueHoldingStroke() {
        val previous = currentStroke ?: run {
            resetState()
            return
        }
        val path = Path().apply { moveTo(touchX, touchY) }
        val continued = try {
            previous.continueStroke(path, 0, holdSegmentDurationMs(), true)
        } catch (_: Exception) {
            resetState()
            return
        }
        gesturePending = true
        val accepted = dispatchGesture(
            GestureDescription.Builder().addStroke(continued).build(),
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gesturePending = false
                    if (releaseRequested || !isHolding) {
                        releaseRequested = false
                        releaseStroke()
                    } else {
                        continueHoldingStroke()
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    resetState()
                }
            },
            null
        )
        if (accepted) {
            currentStroke = continued
        } else {
            resetState()
        }
    }

    // ปล่อยนิ้ว
    fun releaseScreen() {
        if (!isHolding) return

        if (gesturePending) {
            releaseRequested = true
            return
        }

        releaseStroke()
    }

    private fun releaseStroke() {
        val stroke = currentStroke ?: run {
            resetState()
            return
        }

        val path = Path().apply {
            moveTo(touchX, touchY)
        }

        val continuedStroke = try {
            stroke.continueStroke(
                path,
                0,
                holdSegmentDurationMs(),
                false
            )
        } catch (e: Exception) {
            resetState()
            return
        }

        val gesture = GestureDescription.Builder()
            .addStroke(continuedStroke)
            .build()

        gesturePending = true

        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {

                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    resetState()
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    resetState()
                }
            },
            null
        )

        if (!accepted) {
            resetState()
        }
    }

    // แตะหนึ่งครั้ง
    fun tapScreen(x: Float, y: Float) {
        if (isHolding || gesturePending) return

        val path = Path().apply {
            moveTo(x, y)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    100
                )
            )
            .build()

        dispatchGesture(gesture, null, null)
    }

    private fun resetState() {
        detectionOverlay?.setAutoPressing(false)
        isHolding = false
        gesturePending = false
        releaseRequested = false
        currentStroke = null
    }

    override fun onDestroy() {
        releaseScreen()

        detectionOverlay?.hide()
        detectionOverlay = null

        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }
}
