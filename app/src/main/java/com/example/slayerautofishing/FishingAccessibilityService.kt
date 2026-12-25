
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent

class FishingAccessibilityService : AccessibilityService() {

    private var isHolding = false
    private var gesturePending = false
    private var releaseRequested = false

    private var currentX = 0f
    private var currentY = 0f

    private var currentStroke:
        GestureDescription.StrokeDescription? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        releaseScreen()
    }

    fun holdScreen(x: Float, y: Float) {
        if (Build.VERSION.SDK_INT < 26) return
        if (isHolding || gesturePending) return

        currentX = x
        currentY = y

        val path = Path().apply {
            moveTo(x, y)
        }

        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            100,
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

                    if (releaseRequested) {
                        releaseRequested = false
                        dispatchRelease()
                    }
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    resetHold()
                }
            },
            null
        )

        if (accepted) {
            currentStroke = stroke
            isHolding = true
        } else {
            resetHold()
        }
    }

    fun releaseScreen() {
        if (!isHolding) return

        if (gesturePending) {
            releaseRequested = true
            return
        }

        dispatchRelease()
    }

    private fun dispatchRelease() {
        if (Build.VERSION.SDK_INT < 26) {
            resetHold()
            return
        }

        val stroke = currentStroke

        if (stroke == null) {
            resetHold()
            return
        }

        val path = Path().apply {
            moveTo(currentX, currentY)
        }

        val finalStroke = try {
            stroke.continueStroke(
                path,
                0,
                100,
                false
            )
        } catch (e: Exception) {
            resetHold()
            return
        }

        val gesture = GestureDescription.Builder()
            .addStroke(finalStroke)
            .build()

        gesturePending = true

        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {

                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    resetHold()
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    resetHold()
                }
            },
            null
        )

        if (!accepted) {
            resetHold()
        }
    }

    fun tapScreen(x: Float, y: Float) {
        if (isHolding) {
            releaseScreen()
            return
        }

        if (gesturePending) return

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

    private fun resetHold() {
        isHolding = false
        gesturePending = false
        releaseRequested = false
        currentStroke = null
    }

    override fun onDestroy() {
        releaseScreen()
        super.onDestroy()
    }
}
