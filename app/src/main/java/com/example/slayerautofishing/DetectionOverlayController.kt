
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
    private var pressStatusView: TextView? = null
    private var ringParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var pressStatusParams: WindowManager.LayoutParams? = null
    private var roiController: RoiOverlayController? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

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
            createPressStatus()
            setAutoPressing(false)
            updateRing()
            saveSettings()

        } catch (e: Exception) {
            hide()
        }
    }

    private fun createControlPanel() {
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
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
        val roi = makeButton("ตั้งกรอบ ROI")

        val headerRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val collapse = makeButton("ย่อ")
        headerRow.addView(move)
        headerRow.addView(collapse)

        val controlsRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controlsRow.addView(minus)
        controlsRow.addView(size)
        controlsRow.addView(plus)
        controlsRow.addView(roi)
        panel.addView(headerRow)
        panel.addView(controlsRow)

        val timingRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val timingLabel = TextView(service).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(5f), dp(7f), dp(5f), dp(7f))
        }
        fun updateTimingLabel() {
            timingLabel.text = "กดค้าง ${prefs.getInt("hold_segment_ms", 100)} ms"
        }
        fun setTiming(value: Int) {
            prefs.edit().putInt("hold_segment_ms", value.coerceIn(50, 500)).apply()
            updateTimingLabel()
        }
        val slow = makeButton("ช้า")
        val medium = makeButton("กลาง")
        val fast = makeButton("เร็ว")
        val timingMinus = makeButton("−25")
        val timingPlus = makeButton("+25")
        slow.setOnClickListener { setTiming(200) }
        medium.setOnClickListener { setTiming(100) }
        fast.setOnClickListener { setTiming(50) }
        timingMinus.setOnClickListener {
            setTiming(prefs.getInt("hold_segment_ms", 100) - 25)
        }
        timingPlus.setOnClickListener {
            setTiming(prefs.getInt("hold_segment_ms", 100) + 25)
        }
        timingRow.addView(slow)
        timingRow.addView(medium)
        timingRow.addView(fast)
        timingRow.addView(timingMinus)
        timingRow.addView(timingPlus)
        timingRow.addView(timingLabel)
        panel.addView(timingRow)
        updateTimingLabel()

        var expanded = true
        collapse.setOnClickListener {
            expanded = !expanded
            controlsRow.visibility = if (expanded) View.VISIBLE else View.GONE
            timingRow.visibility = if (expanded) View.VISIBLE else View.GONE
            collapse.text = if (expanded) "ย่อ" else "ขยาย"
        }

        roi.setOnClickListener {
            if (roiController == null) {
                roiController = RoiOverlayController(service)
            }
            roiController?.show()
        }

        var startX = 0f
        var startY = 0f
        var panelStartX = 0
        var panelStartY = 0

        move.setOnTouchListener { _, event ->
            val params = panelParams

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    panelStartX = params?.x ?: 0
                    panelStartY = params?.y ?: 0
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY

                    if (params != null) {
                        params.x = (panelStartX + dx.toInt())
                            .coerceIn(0, (screenWidth - dp(90f)).coerceAtLeast(0))
                        params.y = (panelStartY + dy.toInt())
                            .coerceIn(0, (screenHeight - dp(70f)).coerceAtLeast(0))

                        try {
                            windowManager.updateViewLayout(panel, params)
                        } catch (_: Exception) {
                        }
                    }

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
            y = (screenHeight - dp(190f)).coerceAtLeast(dp(70f))
        }

        panelView = panel
        panelParams = pp
        windowManager.addView(panel, pp)
    }

    private fun createPressStatus() {
        val status = TextView(service).apply {
            text = "● รอการกด"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 75, 75, 75))
                cornerRadius = dp(18f).toFloat()
            }
            elevation = dp(6f).toFloat()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(14f)
            y = dp(70f)
        }

        pressStatusView = status
        pressStatusParams = params
        windowManager.addView(status, params)
    }

    // สีเขียวแสดงเฉพาะเมื่อ Android รับคำสั่งกดค้างแล้ว
    fun setAutoPressing(pressing: Boolean) {
        mainHandler.post {
            val status = pressStatusView ?: return@post
            status.text = if (pressing) "● กำลังกดค้าง" else "● รอการกด"
            status.background = GradientDrawable().apply {
                setColor(
                    if (pressing) Color.rgb(20, 145, 65)
                    else Color.argb(220, 75, 75, 75)
                )
                cornerRadius = dp(18f).toFloat()
            }
            status.invalidate()
        }
    }

    // แสดงเหตุผลที่ยังไม่สั่งกด เพื่อไม่ให้ผู้ใช้เห็นคำว่า "รอการกด" อย่างเดียว
    fun setAutoWaitingStatus(message: String) {
        mainHandler.post {
            val status = pressStatusView ?: return@post
            status.text = "● $message"
            status.background = GradientDrawable().apply {
                setColor(Color.argb(230, 75, 75, 75))
                cornerRadius = dp(18f).toFloat()
            }
            status.invalidate()
        }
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
        .putInt("ring_screen_width", screenWidth)
        .putInt("ring_screen_height", screenHeight)
        .putBoolean("ring_enabled", true)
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
            pressStatusView?.let {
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

        roiController?.hide()
        roiController = null
        ringView = null
        panelView = null
        pressStatusView = null
        ringParams = null
        panelParams = null
        pressStatusParams = null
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
