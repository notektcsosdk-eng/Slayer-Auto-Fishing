
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class FishingAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // รอรับเหตุการณ์จากหน้าจอ
    }

    override fun onInterrupt() {
        // หยุดการทำงานเมื่อระบบสั่ง
    }

    fun tapScreen(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path, 0, 100
                )
            )
            .build()

        dispatchGesture(gesture, null, null)
    }
}
