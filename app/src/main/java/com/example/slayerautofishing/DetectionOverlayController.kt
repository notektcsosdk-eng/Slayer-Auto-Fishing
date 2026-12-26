
package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

class DetectionOverlayController(
    private val service: AccessibilityService
) {
    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val prefs =
        service.getSharedPreferences("fishing_detection", Context.MODE_PRIVATE)

    private val density = service.resources.displayMetrics.density

    private var ringView: RingView? = null
    private var panelView: LinearLayout? = null
    private var ringParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var screenWidth = 0
    private var screenHeight = 0

    private var centerX = 0f
    private var centerY = 0f
    private var innerRadius = 90f * density
    private var outerRadius = 145f * density

    private fun dp(value: Float): Int = (value * density).toInt()

    fun show() {
        if (ringView != null) return

        try {
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)

            screenWidth = metrics.widthPixels
            screenHeight = metrics.heightPixels

            centerX = prefs.getFloat(
                "ring_center_x",
                screenWidth / 2f
            )
            centerY = prefs.getFloat(
                "ring_center_y",
                screenHeight / 2f
            )
            innerRadius = prefs.getFloat(
                "ring_inner_radius",
                90f * density
            )
            outerRadius = prefs.getFloat(
                "ring_outer_radius",
                145f * density
            )

            innerRadius = innerRadius.coerceAtLeast(20f * density)
            outerRadius = outerRadius.coerceAtLeast(innerRadius + 20f * density)

            val ring = RingView(service)
            ringView = ring

            val rp = WindowManager.LayoutParams(
                screenWidth,
                screenHeight,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }

            ringParams = rp
            windowManager.addView(ring, rp)

            createControlPanel()
            updateRing()
            saveSettings()

        } catch (e: Exception) {
            hide()
        }
    }

    private fun createControlPanel() {
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.argb(225, 30, 30, 30))
                cornerRadius = dp(10f).toFloat()
            }
        }

        val move = makeButton("ลากย้ายวง")
        val minus = makeButton("−")
        val size = makeButton("ขนาด")
        val plus = makeButton("+")

        panel.addView(move)
        panel.addView(minus)
        panel.addView(size)
        panel.addView(plus)

        var startX = 0f
        var startY = 0f
        var startCenterX = 0f
        var startCenterY = 0f

        move.setOnTouchListener { _, event ->
            val params = panelParams

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    startCenterX = centerX
                    startCenterY = centerY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY

                    centerX = (startCenterX + dx)
                        .coerceIn(0f, screenWidth.toFloat())
                    centerY = (startCenterY + dy)
                        .coerceIn(0f, screenHeight.toFloat())

                    if (params != null) {
                        params.x = (params.x + dx.toInt()).coerceAtLeast(0)
                        params.y = (params.y + dy.toInt()).coerceAtLeast(0)

                        try {
                            windowManager.updateViewLayout(panel, params)
                        } catch (_: Exception) {
                        }
                    }

                    updateRing()
                    saveSettings()
                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> true

                else -> true
            }
        }

        minus.setOnClickListener {
            innerRadius = max(20f * density, innerRadius - 10f * density)
            outerRadius = max(innerRadius + 20f * density, outerRadius - 10f * density)
            updateRing()
            saveSettings()
        }

        plus.setOnClickListener {
            innerRadius += 10f * density
            outerRadius += 10f * density
            updateRing()
            saveSettings()
        }

        val pp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12f)
            y = dp(70f)
        }

        panelView = panel
        panelParams = pp
        windowManager.addView(panel, pp)
    }

    private fun makeButton(label: String): TextView {
        return TextView(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(9f), dp(8f), dp(9f), dp(8f))
            isClickable = true
        }
    }

    private fun updateRing() {
        ringView?.invalidate()
    }

    private fun saveSettings() {
        prefs.edit()
            .putFloat("ring_center_x", centerX)
            .putFloat("ring_center_y", centerY)
            .putFloat("ring_inner_radius", innerRadius)
            .putFloat("ring_outer_radius", outerRadius)
            .putBoolean("ring_enabled", true)
            .putInt("ring_screen_width", screenWidth)
            .putInt("ring_screen_height", screenHeight)
            .apply()
    }

    fun hide() {
        try {
            ringView?.let {
                windowManager.removeView(it)
            }
        } catch (_: Exception) {
        }

        try {
            panelView?.let {
                windowManager.removeView(it)
            }
        } catch (_: Exception) {
        }

        ringView = null
        panelView = null
        ringParams = null
        panelParams = null
    }

    private inner class RingView(context: Context) : View(context) {
        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 220, 255)
            style = Paint.Style.STROKE
            strokeWidth = dp(3f).toFloat()
        }

        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 220, 255)
            style = Paint.Style.STROKE
            strokeWidth = dp(2f).toFloat()
            alpha = 150
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            canvas.drawCircle(
                centerX,
                centerY,
                outerRadius,
                outerPaint
            )

            canvas.drawCircle(
                centerX,
                centerY,
                innerRadius,
                innerPaint
            )
        }
    }
}
