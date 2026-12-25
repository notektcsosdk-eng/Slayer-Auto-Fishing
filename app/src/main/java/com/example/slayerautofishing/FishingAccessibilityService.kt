
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class FishingAccessibilityService : AccessibilityService() {

    private var isHolding = false
    private var currentX = 0f
    private var currentY = 0f

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        releaseScreen()
    }

    fun holdScreen(x: Float, y: Float) {
        if (isHolding) return

        currentX = x
        currentY = y

        val path = Path().apply {
            moveTo(x, y)
        }

        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            60,
            true
        )

        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        isHolding = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    isHolding = true
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    isHolding = false
                }
            },
            null
        )
    }

    fun releaseScreen() {
        if (!isHolding) return

        val path = Path().apply {
            moveTo(currentX, currentY)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    60
                )
            )
            .build()

        dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    isHolding = false
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    isHolding = false
                }
            },
            null
        )
    }

    fun tapScreen(x: Float, y: Float) {
        if (isHolding) {
            releaseScreen()
            return
        }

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
}
