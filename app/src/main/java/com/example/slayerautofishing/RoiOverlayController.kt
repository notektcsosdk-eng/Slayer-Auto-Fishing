package com.example.slayerautofishing

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PixelFormat
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Full-screen adjustable region-of-interest editor shown above the target app. */
internal class RoiOverlayController(
    private val service: AccessibilityService
) {
    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs =
        service.getSharedPreferences("fishing_detection", Context.MODE_PRIVATE)
    private val density = service.resources.displayMetrics.density

    private var editorView: EditorView? = null
    private var controlsView: LinearLayout? = null
    private var width = 0
    private var height = 0
    private val bounds = RectF()
    private var dragMode = DragMode.NONE
    private var downX = 0f
    private var downY = 0f
    private var startBounds = RectF()

    private enum class DragMode { NONE, MOVE, LEFT, TOP, RIGHT, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    fun show() {
        if (editorView != null) return
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        width = metrics.widthPixels
        height = metrics.heightPixels

        val hasSaved = prefs.getBoolean("roi_enabled", false)
        bounds.set(
            if (hasSaved) prefs.getFloat("roi_left", width * 0.05f) else width * 0.05f,
            if (hasSaved) prefs.getFloat("roi_top", height * 0.05f) else height * 0.05f,
            if (hasSaved) prefs.getFloat("roi_right", width * 0.95f) else width * 0.95f,
            if (hasSaved) prefs.getFloat("roi_bottom", height * 0.95f) else height * 0.95f
        )
        clampBounds()

        val editor = EditorView()
        editorView = editor
        val editorParams = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        windowManager.addView(editor, editorParams)

        val controls = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(Color.argb(235, 25, 30, 40))
        }
        controls.addView(makeButton("บันทึก ROI") {
            prefs.edit()
                .putFloat("roi_left", bounds.left)
                .putFloat("roi_top", bounds.top)
                .putFloat("roi_right", bounds.right)
                .putFloat("roi_bottom", bounds.bottom)
                .putInt("roi_screen_width", width)
                .putInt("roi_screen_height", height)
                .putBoolean("roi_enabled", true)
                .apply()
            hide()
        })
        controls.addView(makeButton("ยกเลิก") { hide() })
        controlsView = controls
        val controlParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(28)
        }
        windowManager.addView(controls, controlParams)
    }

    private fun makeButton(label: String, action: () -> Unit): TextView =
        TextView(service).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { action() }
        }

    fun hide() {
        try { editorView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { controlsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        editorView = null
        controlsView = null
        dragMode = DragMode.NONE
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun clampBounds() {
        val minSize = dp(80).toFloat()
        bounds.left = bounds.left.coerceIn(0f, max(0f, width - minSize))
        bounds.top = bounds.top.coerceIn(0f, max(0f, height - minSize))
        bounds.right = bounds.right.coerceIn(bounds.left + minSize, width.toFloat())
        bounds.bottom = bounds.bottom.coerceIn(bounds.top + minSize, height.toFloat())
    }

    private fun selectDragMode(x: Float, y: Float): DragMode {
        val edge = dp(32).toFloat()
        val nearLeft = abs(x - bounds.left) <= edge
        val nearRight = abs(x - bounds.right) <= edge
        val nearTop = abs(y - bounds.top) <= edge
        val nearBottom = abs(y - bounds.bottom) <= edge
        return when {
            nearLeft && nearTop -> DragMode.TOP_LEFT
            nearRight && nearTop -> DragMode.TOP_RIGHT
            nearLeft && nearBottom -> DragMode.BOTTOM_LEFT
            nearRight && nearBottom -> DragMode.BOTTOM_RIGHT
            nearLeft && y in bounds.top..bounds.bottom -> DragMode.LEFT
            nearRight && y in bounds.top..bounds.bottom -> DragMode.RIGHT
            nearTop && x in bounds.left..bounds.right -> DragMode.TOP
            nearBottom && x in bounds.left..bounds.right -> DragMode.BOTTOM
            bounds.contains(x, y) -> DragMode.MOVE
            else -> DragMode.NONE
        }
    }

    private inner class EditorView : View(service) {
        private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(125, 0, 0, 0)
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(45, 30, 210, 255)
            style = Paint.Style.FILL
        }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 220, 255)
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
        }
        private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
            canvas.drawRect(bounds, fill)
            canvas.drawRect(bounds, border)
            val r = dp(9).toFloat()
            listOf(
                bounds.left to bounds.top, bounds.right to bounds.top,
                bounds.left to bounds.bottom, bounds.right to bounds.bottom
            ).forEach { (x, y) -> canvas.drawCircle(x, y, r, handle) }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = dp(15).toFloat()
                setShadowLayer(3f, 1f, 1f, Color.BLACK)
            }
            canvas.drawText("ลากกรอบเพื่อย้าย • ลากมุมเพื่อปรับขนาด", dp(14).toFloat(), dp(32).toFloat(), textPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    startBounds = RectF(bounds)
                    dragMode = selectDragMode(downX, downY)
                    if (dragMode == DragMode.NONE) {
                        bounds.set(downX - bounds.width() / 2f, downY - bounds.height() / 2f,
                            downX + bounds.width() / 2f, downY + bounds.height() / 2f)
                        clampBounds()
                        startBounds = RectF(bounds)
                        dragMode = DragMode.MOVE
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    when (dragMode) {
                        DragMode.MOVE -> bounds.set(startBounds).also { bounds.offset(dx, dy) }
                        DragMode.LEFT -> bounds.left = startBounds.left + dx
                        DragMode.TOP -> bounds.top = startBounds.top + dy
                        DragMode.RIGHT -> bounds.right = startBounds.right + dx
                        DragMode.BOTTOM -> bounds.bottom = startBounds.bottom + dy
                        DragMode.TOP_LEFT -> { bounds.left = startBounds.left + dx; bounds.top = startBounds.top + dy }
                        DragMode.TOP_RIGHT -> { bounds.right = startBounds.right + dx; bounds.top = startBounds.top + dy }
                        DragMode.BOTTOM_LEFT -> { bounds.left = startBounds.left + dx; bounds.bottom = startBounds.bottom + dy }
                        DragMode.BOTTOM_RIGHT -> { bounds.right = startBounds.right + dx; bounds.bottom = startBounds.bottom + dy }
                        DragMode.NONE -> Unit
                    }
                    clampBounds()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragMode = DragMode.NONE
                    return true
                }
            }
            return true
        }
    }
}
