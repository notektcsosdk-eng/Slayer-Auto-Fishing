
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class FishingAccessibilityService : AccessibilityService() {

    companion object {
        var instance: FishingAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i("FishingAccessibility", "เชื่อมต่อแล้ว")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
        Log.w("FishingAccessibility", "บริการถูกขัดจังหวะ")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    // แตะหน้าจอหนึ่งครั้ง
    fun tapScreen(x: Float, y: Float) {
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

        dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(
                    gestureDescription: GestureDescription
                ) {
                    Log.i("FishingAccessibility", "แตะสำเร็จ")
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription
                ) {
                    Log.w("FishingAccessibility", "แตะถูกยกเลิก")
                }
            },
            null
        )
    }

    // กดค้างตามระยะเวลาที่กำหนด
    fun holdScreen(
        x: Float,
        y: Float,
        durationMs: Long
    ) {
        val duration = durationMs.coerceIn(100L, 60000L)

        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 1f, y)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    duration
                )
            )
            .build()

        dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(
                    gestureDescription: GestureDescription
                ) {
                    Log.i(
                        "FishingAccessibility",
                        "กดค้างครบ ${duration}ms"
                    )
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription
                ) {
                    Log.w(
                        "FishingAccessibility",
                        "การกดค้างถูกยกเลิก"
                    )
                }
            },
            null
        )
    }
}
