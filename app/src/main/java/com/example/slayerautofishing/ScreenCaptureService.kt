package com.example.slayerautofishing

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val handler = Handler(Looper.getMainLooper())
    private var lastAnalysisTime = 0L
    private var lastNotificationTime = 0L
    private var acquiredFrameCount = 0L
    private var nullFrameCount = 0L

    // ระบบกดอัตโนมัติยังปิดไว้
    private val autoPressController = AutoPressController()

    private val autoSafetyRelease = Runnable {
        releaseAutomaticPress()
        Log.w("AutoFishing", "ปล่อยนิ้วเพื่อความปลอดภัย")
    }

    private val channelId = "screen_capture"
    private val notificationId = 1001
    private val predictionTime = 0.25f

    private data class CircleResult(
        val found: Boolean,
        val centerX: Float,
        val centerY: Float,
        val radius: Float,
        val pixels: Int
    )

    private data class MotionResult(
        val velocityX: Float,
        val velocityY: Float,
        val speed: Float,
        val radiusSpeed: Float,
        val predictedX: Float,
        val predictedY: Float,
        val predictedRadius: Float
    )

    private data class RingEdgeResult(
        val blueInnerRadius: Float,
        val yellowOuterRadius: Float,
        val gap: Float,
        val confidence: Int,
        val valid: Boolean,
        val centerOffset: Float,
        val radiusDifference: Float,
        val centered: Boolean
    )

    private var previousBlueX = 0f
    private var previousBlueY = 0f
    private var previousBlueTime = 0L
    private var hasPreviousBlue = false

    private var previousYellowX = 0f
    private var previousYellowY = 0f
    private var previousYellowRadius = 0f
    private var previousYellowTime = 0L
    private var hasPreviousYellow = false

    // เก็บภาพความสว่างเฟรมก่อนหน้าเพื่อทดลองตรวจจับการเคลื่อนไหว
    private var previousLuma = ByteArray(0)
    private var hasPreviousFrame = false
    private var previousMotionX = 0f
    private var previousMotionY = 0f
    private var hasPreviousMotion = false

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                // Android may stop projection outside the app. Release dependent
                // resources without calling stop() on an already-stopped projection.
                releaseAutomaticPress()
                releaseCapture(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        try {
            // A projection token is single-use on Android 14+. Ignore duplicate
            // start commands rather than attempting to reuse an active session.
            if (projection != null || virtualDisplay != null) {
                Log.w("FishingDetector", "ละเว้นคำสั่งเริ่มจับภาพซ้ำ")
                return START_NOT_STICKY
            }

            val resultCode =
                intent?.getIntExtra("resultCode", 0) ?: 0

            val data = if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableExtra(
                    "data",
                    Intent::class.java
                )
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra<Intent>("data")
            }

            if (resultCode != Activity.RESULT_OK || data == null) {
                stopSelf()
                return START_NOT_STICKY
            }

            val notification = createNotification("กำลังอ่านภาพหน้าจอ")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(notificationId, notification)
            }

            val manager = getSystemService(
                MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                Log.e("FishingDetector", "MediaProjection ไม่พร้อมใช้งาน")
                stopSelf()
                return START_NOT_STICKY
            }

            val metrics = DisplayMetrics()
            val windowManager =
                getSystemService(WINDOW_SERVICE) as WindowManager

            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)

            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi.takeIf { it > 0 }
                ?: resources.displayMetrics.densityDpi

            if (width <= 0 || height <= 0 || density <= 0) {
                throw IllegalStateException("Invalid display metrics: ${width}x${height}, densityDpi=$density")
            }

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            imageReader = reader
            projection?.registerCallback(projectionCallback, handler)

            reader.setOnImageAvailableListener({ source ->
                var image: Image? = null
                try {
                    image = source.acquireLatestImage()
                    if (image == null) {
                        nullFrameCount++
                        getSharedPreferences("fishing_detection", MODE_PRIVATE).edit()
                            .putLong("frame_null_count", nullFrameCount)
                            .putLong("frame_last_null_time", System.currentTimeMillis())
                            .putString("capture_state", "รอเฟรมภาพ")
                            .apply()
                        return@setOnImageAvailableListener
                    }
                    acquiredFrameCount++
                    getSharedPreferences("fishing_detection", MODE_PRIVATE).edit()
                        .putLong("frame_count", acquiredFrameCount)
                        .putLong("frame_null_count", nullFrameCount)
                        .putLong("frame_last_timestamp", System.currentTimeMillis())
                        .putInt("frame_last_width", image.width)
                        .putInt("frame_last_height", image.height)
                        .putString("capture_state", "รับเฟรมภาพแล้ว")
                        .apply()
                    analyzeImage(image)
                } catch (e: Exception) {
                    Log.e("FishingDetector", "อ่านภาพไม่สำเร็จ", e)
                    getSharedPreferences("fishing_detection", MODE_PRIVATE).edit()
                        .putString("capture_state", "อ่านเฟรมผิดพลาด: ${e.javaClass.simpleName}")
                        .apply()
                    releaseAutomaticPress()
                } finally {
                    try {
                        image?.close()
                    } catch (closeError: Exception) {
                        Log.w("FishingDetector", "คืนบัฟเฟอร์ภาพไม่สำเร็จ", closeError)
                    }
                }
            }, handler)

            virtualDisplay = projection?.createVirtualDisplay(
                "SlayerAutoFishing", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, handler
            )

            if (virtualDisplay == null) {
                releaseAutomaticPress()
                releaseCapture(true)
                stopSelf()
            }

        } catch (e: Exception) {
            Log.e("FishingDetector", "เริ่มจับภาพไม่สำเร็จ", e)
            releaseAutomaticPress()
            releaseCapture(true)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun analyzeImage(image: Image) {
        val now = SystemClock.elapsedRealtime()

        if (now - lastAnalysisTime < 80) return
        lastAnalysisTime = now

        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        // อ่านภาพถี่ขึ้นเพื่อไม่ให้ข้ามเส้นวงเหลืองที่บาง
        val step = 2
        val gridWidth = (image.width + step - 1) / step
        val gridHeight = (image.height + step - 1) / step
        val total = gridWidth * gridHeight

        val blueMask = BooleanArray(total)
        val yellowMask = BooleanArray(total)
        // ค้นหาสีเหลืองทั่วหน้าจอ แยกจากเขตวงแหวน เพื่อไม่ให้เป้าหมายหายเมื่ออยู่นอกเขต
        val yellowGlobalMask = BooleanArray(total)
        val motionMask = BooleanArray(total)
        if (previousLuma.size != total) {
            previousLuma = ByteArray(total)
            hasPreviousFrame = false
        }
        var motionCount = 0

        // อ่านค่าตำแหน่งและขนาดวงแหวน
        val prefs = getSharedPreferences(
            "fishing_detection",
            MODE_PRIVATE
        )

        val ringEnabled = prefs.getBoolean("ring_enabled", false)
        val ringScreenWidth = prefs.getInt("ring_screen_width", 0)
        val ringScreenHeight = prefs.getInt("ring_screen_height", 0)

        val roiEnabled = prefs.getBoolean("roi_enabled", false)
        val roiScreenWidth = prefs.getInt("roi_screen_width", 0)
        val roiScreenHeight = prefs.getInt("roi_screen_height", 0)
        val roiLeft = prefs.getFloat("roi_left", 0f)
        val roiTop = prefs.getFloat("roi_top", 0f)
        val roiRight = prefs.getFloat("roi_right", image.width.toFloat())
        val roiBottom = prefs.getFloat("roi_bottom", image.height.toFloat())
        val roiScaleX = if (roiScreenWidth > 0) roiScreenWidth.toFloat() / image.width else 1f
        val roiScaleY = if (roiScreenHeight > 0) roiScreenHeight.toFloat() / image.height else 1f

        val ringCenterX = prefs.getFloat("ring_center_x", 0f)
        val ringCenterY = prefs.getFloat("ring_center_y", 0f)
        val ringInner = prefs.getFloat("ring_inner_radius", 0f)
        val ringOuter = prefs.getFloat("ring_outer_radius", 0f)

        val ringReady =
            ringEnabled &&
            ringScreenWidth > 0 &&
            ringScreenHeight > 0 &&
            ringInner > 0f &&
            ringOuter > ringInner

        // แปลงพิกัดภาพให้ตรงกับพิกัดหน้าจอ
        val scaleX = if (ringReady) {
            ringScreenWidth.toFloat() / image.width
        } else {
            0f
        }

        val scaleY = if (ringReady) {
            ringScreenHeight.toFloat() / image.height
        } else {
            0f
        }

        val innerSquared = ringInner * ringInner
        val outerSquared = ringOuter * ringOuter

        var blueCount = 0
        var yellowCount = 0
        var blueScreenCount = 0
        var yellowScreenCount = 0
        var roiSampleCount = 0
        var roiNonBlackCount = 0
        var roiBrightnessTotal = 0L
        var roiBrightnessMax = 0
        val hsv = FloatArray(3)

        val blueScanInner = if (ringReady) {
            (ringInner - maxOf(24f, ringInner * 0.30f)).coerceAtLeast(0f)
        } else 0f
        val blueScanOuter = if (ringReady) {
            ringOuter + maxOf(24f, ringOuter * 0.18f)
        } else 0f
        val blueScanInnerSquared = blueScanInner * blueScanInner
        val blueScanOuterSquared = blueScanOuter * blueScanOuter

        for (gy in 0 until gridHeight) {
            val y = gy * step

            for (gx in 0 until gridWidth) {
                val x = gx * step
                val position = gy * gridWidth + gx

                val index = y * rowStride + x * pixelStride
                if (index + 2 >= buffer.limit()) continue

                // Apply the saved screen-coordinate ROI before color/motion analysis.
                if (roiEnabled && roiScreenWidth > 0 && roiScreenHeight > 0) {
                    val roiX = x * roiScaleX
                    val roiY = y * roiScaleY
                    if (roiX < roiLeft || roiX > roiRight ||
                        roiY < roiTop || roiY > roiBottom
                    ) continue
                }

                val red = buffer.get(index).toInt() and 0xFF
                val green = buffer.get(index + 1).toInt() and 0xFF
                val blue = buffer.get(index + 2).toInt() and 0xFF
                val brightness = (red + green + blue) / 3
                roiSampleCount++
                roiBrightnessTotal += brightness
                if (brightness > roiBrightnessMax) roiBrightnessMax = brightness
                if (red > 8 || green > 8 || blue > 8) roiNonBlackCount++

                // HSV รองรับทั้งสีฟ้าอมเขียวและฟ้าสดที่เกิดจากแสง/การบีบอัดภาพ
                Color.RGBToHSV(red, green, blue, hsv)
                val hue = hsv[0]
                val saturation = hsv[1]
                val value = hsv[2]
                val isBlue = hue in 155f..252f &&
                    saturation >= 0.22f &&
                    value >= 0.28f &&
                    blue >= red * 1.05f &&
                    green >= red * 1.04f
                val isYellow = red > 150 && green > 110 && blue < 130 && red > blue * 1.4
                if (isBlue) blueScreenCount++
                if (isYellow) {
                    yellowScreenCount++
                    yellowGlobalMask[position] = true
                }

                // ถ้าไม่มีข้อมูลวงแหวน จะไม่นำพิกัดไปใช้ตรวจจับเป้าหมาย
                if (!ringReady) continue

                val screenX = x * scaleX
                val screenY = y * scaleY
                val dx = screenX - ringCenterX
                val dy = screenY - ringCenterY
                val distanceSquared = dx * dx + dy * dy

                // วงสีเหลืองยังใช้เขตเดิม ส่วนวงสีฟ้าขยายขอบสแกนเล็กน้อย
                // เพื่อรองรับเส้นวงจริงที่หนา/เบลอและความคลาดเคลื่อนของ ROI
                val inDetectionZone =
                    distanceSquared >= innerSquared &&
                    distanceSquared <= outerSquared
                val inBlueDetectionZone =
                    distanceSquared >= blueScanInnerSquared &&
                    distanceSquared <= blueScanOuterSquared

                // เปรียบเทียบความสว่างกับเฟรมก่อนหน้า เฉพาะในเขตวงแหวน
                val luma = (red * 30 + green * 59 + blue * 11) / 100
                if (inDetectionZone && hasPreviousFrame) {
                    val difference = kotlin.math.abs(luma - (previousLuma[position].toInt() and 0xFF))
                    if (difference >= 25) {
                        motionMask[position] = true
                        motionCount++
                    }
                }
                previousLuma[position] = luma.toByte()

                if (isBlue && inBlueDetectionZone) {
                    blueMask[position] = true
                    blueCount++
                }

                if (!inDetectionZone) continue

                if (isYellow) {
                    yellowMask[position] = true
                    yellowCount++
                }
            }
        }

        hasPreviousFrame = ringReady

        // กรองการเคลื่อนไหว: รับเฉพาะจุดที่เปลี่ยนแปลงและอยู่ใกล้กลุ่มสีเหลือง
        // ระยะ 3 ช่องกริด = ประมาณ 12 px เพื่อรองรับขอบวัตถุที่ขยับระหว่างเฟรม
        val yellowMotionMask = BooleanArray(total)
        var yellowMotionCount = 0
        val yellowNeighborhood = 3

        if (yellowCount > 0) {
            for (position in motionMask.indices) {
                if (!motionMask[position]) continue

                val gx = position % gridWidth
                val gy = position / gridWidth
                var nearYellow = false

                for (dy in -yellowNeighborhood..yellowNeighborhood) {
                    val ny = gy + dy
                    if (ny !in 0 until gridHeight) continue

                    for (dx in -yellowNeighborhood..yellowNeighborhood) {
                        val nx = gx + dx
                        if (nx !in 0 until gridWidth) continue
                        if (yellowMask[ny * gridWidth + nx]) {
                            nearYellow = true
                            break
                        }
                    }
                    if (nearYellow) break
                }

                if (nearYellow) {
                    yellowMotionMask[position] = true
                    yellowMotionCount++
                }
            }
        }

        val motionCircle = findLargestGroup(
            yellowMotionMask,
            gridWidth,
            gridHeight,
            step,
            previousMotionX,
            previousMotionY,
            hasPreviousMotion
        )
        if (motionCircle.found) {
            previousMotionX = motionCircle.centerX
            previousMotionY = motionCircle.centerY
            hasPreviousMotion = true
        } else {
            hasPreviousMotion = false
        }

        // เลือกกลุ่มสีขนาดเล็กที่มีรูปร่างกะทัดรัด เพื่อจับตัวปลา/เบ็ด
        // แทนการเลือกเส้นวงแหวนซึ่งเป็นกลุ่มสีขนาดใหญ่
        val blueCircle = findMarkerGroup(
            blueMask,
            gridWidth,
            gridHeight,
            step,
            previousBlueX,
            previousBlueY,
            hasPreviousBlue
        )

        val yellowCircle = findMarkerGroup(
            yellowGlobalMask,
            gridWidth,
            gridHeight,
            step,
            previousYellowX,
            previousYellowY,
            hasPreviousYellow
        )

        // วัดระยะจากจุดศูนย์กลางวงควบคุมถึงเป้าหมายสีฟ้า
        // และหารัศมีขอบวงเหลืองจากกลุ่มพิกเซลสีเหลืองรอบจุดศูนย์กลางเดียวกัน
        val edgeResult = measureRadialOverlap(
            yellowGlobalMask,
            gridWidth,
            gridHeight,
            step,
            blueCircle,
            ringCenterX,
            ringCenterY,
            ringInner,
            ringOuter,
            scaleX,
            scaleY
        )

        val blueMotion = calculateBlueMotion(blueCircle, now)
        val yellowMotion = calculateYellowMotion(yellowCircle, now)

        prefs.edit()
            .putInt("blue_count", blueCount)
            .putInt("yellow_count", yellowCount)
            .putInt("blue_screen_count", blueScreenCount)
            .putInt("yellow_screen_count", yellowScreenCount)
            .putInt("motion_count", motionCount)
            .putInt("roi_sample_count", roiSampleCount)
            .putInt("roi_non_black_count", roiNonBlackCount)
            .putInt("roi_brightness_max", roiBrightnessMax)
            .putFloat("roi_brightness_average", if (roiSampleCount > 0) roiBrightnessTotal.toFloat() / roiSampleCount else 0f)
            .putBoolean("roi_is_black", roiSampleCount == 0 || roiNonBlackCount == 0)
            .putString("capture_state", "จับภาพทำงานปกติ")
            .putInt("motion_target_count", yellowMotionCount)
            .putBoolean("motion_found", motionCircle.found)
            .putFloat("motion_center_x", motionCircle.centerX)
            .putFloat("motion_center_y", motionCircle.centerY)
            .putFloat("motion_radius", motionCircle.radius)

            .putBoolean("blue_found", blueCircle.found)
            .putBoolean("yellow_found", yellowCircle.found)

            .putFloat("blue_center_x", blueCircle.centerX)
            .putFloat("blue_center_y", blueCircle.centerY)
            .putFloat("blue_radius", blueCircle.radius)

            .putFloat("yellow_center_x", yellowCircle.centerX)
            .putFloat("yellow_center_y", yellowCircle.centerY)
            .putFloat("yellow_radius", yellowCircle.radius)

            .putFloat("blue_velocity_x", blueMotion.velocityX)
            .putFloat("blue_velocity_y", blueMotion.velocityY)
            .putFloat("blue_speed", blueMotion.speed)
            .putFloat("blue_predicted_x", blueMotion.predictedX)
            .putFloat("blue_predicted_y", blueMotion.predictedY)

            .putFloat("yellow_velocity_x", yellowMotion.velocityX)
            .putFloat("yellow_velocity_y", yellowMotion.velocityY)
            .putFloat("yellow_speed", yellowMotion.speed)
            .putFloat("yellow_radius_speed", yellowMotion.radiusSpeed)
            .putFloat("yellow_predicted_x", yellowMotion.predictedX)
            .putFloat("yellow_predicted_y", yellowMotion.predictedY)
            .putFloat("yellow_predicted_radius", yellowMotion.predictedRadius)

            .putFloat("blue_inner_radius", edgeResult.blueInnerRadius)
            .putFloat("yellow_outer_radius", edgeResult.yellowOuterRadius)
            .putFloat("edge_gap", edgeResult.gap)
            .putInt("edge_confidence", edgeResult.confidence)
            .putBoolean("edge_valid", edgeResult.valid)
            .putFloat("circle_center_offset", edgeResult.centerOffset)
            .putFloat("circle_radius_difference", edgeResult.radiusDifference)
            .putBoolean("circles_centered", edgeResult.centered)

            .putLong("last_analysis_time", now)
            .apply()

        // จุดแตะควบคุมอยู่กลางวงขอบเขตที่ผู้ใช้สร้างไว้
        // ไม่ใช้ตำแหน่งตัวปลา/ตัวเบ็ดเป็นพิกัดแตะ
        val pressX = ringCenterX
        val pressY = ringCenterY

        prefs.edit()
            .putFloat("auto_touch_x", pressX)
            .putFloat("auto_touch_y", pressY)
            .putBoolean("auto_touch_point_valid", ringReady)
            .apply()

        val autoEnabled = prefs.getBoolean("auto_fishing_enabled", false)
        updateAutomaticPress(
            edgeResult,
            yellowCircle,
            pressX,
            pressY,
            autoEnabled
        )

        Log.i(
            "FishingDetector",
            "วงแหวนพร้อม=$ringReady " +
            "เคลื่อนไหว=$motionCount พบ=${motionCircle.found} " +
            "ฟ้า=${blueMotion.speed} " +
            "เหลือง=${yellowMotion.speed} " +
            "ขอบฟ้า=${edgeResult.blueInnerRadius} " +
            "ขอบเหลือง=${edgeResult.yellowOuterRadius} " +
            "ช่องว่าง=${edgeResult.gap} " +
            "ความเชื่อมั่น=${edgeResult.confidence}% " +
            "ใช้ได้=${edgeResult.valid}"
        )

        if (now - lastNotificationTime >= 1000) {
            lastNotificationTime = now

            val blueText = if (blueCircle.found) {
                "พบกลุ่มสีฟ้า"
            } else {
                "ไม่พบวงฟ้า"
            }

            val yellowText = if (yellowCircle.found) {
                "พบกลุ่มสีเหลือง"
            } else {
                "ไม่พบวงเหลือง"
            }

            val edgeText = if (edgeResult.valid) {
                "ช่องว่าง ${edgeResult.gap.toInt()} px"
            } else {
                "ยังวัดขอบไม่ชัด"
            }

            updateNotification(
                if (ringReady) {
                    "$blueText | $yellowText | $edgeText"
                } else {
                    "ยังไม่มีข้อมูลวงแหวน"
                }
            )
        }
    }

    private fun updateAutomaticPress(
        edge: RingEdgeResult,
        yellow: CircleResult,
        touchX: Float,
        touchY: Float,
        enabled: Boolean
    ) {
        val accessibility = FishingAccessibilityService.instance
        if (accessibility != null &&
            autoPressController.isPressing &&
            !accessibility.isGestureActive
        ) {
            autoPressController.onGestureLost()
        }

        if (!enabled || accessibility == null) {
            releaseAutomaticPress()
            return
        }

        handler.removeCallbacks(autoSafetyRelease)
        handler.postDelayed(autoSafetyRelease, 700L)

        val waitingMessage = when {
            !edge.valid -> "ตรวจจับขอบวงเหลืองไม่ได้"
            edge.confidence < AutoPressController.MIN_CONFIDENCE ->
                "ความชัดเจนไม่พอ (${edge.confidence}/100)"
            edge.gap > AutoPressController.HOLD_GAP ->
                "พบเป้าหมาย • กำลังสั่งกด"
            edge.gap <= AutoPressController.RELEASE_GAP ->
                "ขอบวงถึงเป้าหมาย • รอปล่อย"
            else -> "กำลังติดตามระยะวงแหวน"
        }
        accessibility.showAutoWaitingStatus(waitingMessage)

        when (autoPressController.update(edge.valid, edge.confidence, edge.gap)) {
            AutoPressController.Action.HOLD -> {
                val accepted = accessibility.holdScreen(touchX, touchY)
                autoPressController.onHoldResult(accepted)
                if (accepted) {
                    Log.i("AutoFishing", "เริ่มกดค้าง gap=${edge.gap}")
                } else {
                    Log.w("AutoFishing", "เริ่มกดค้างไม่สำเร็จ")
                }
            }
            AutoPressController.Action.RELEASE -> {
                accessibility.releaseScreen()
                Log.i("AutoFishing", "ปล่อยนิ้ว gap=${edge.gap}")
            }
            AutoPressController.Action.NONE -> Unit
        }
    }

    private fun releaseAutomaticPress() {
        handler.removeCallbacks(autoSafetyRelease)
        val shouldRelease = autoPressController.forceRelease() ==
            AutoPressController.Action.RELEASE
        if (shouldRelease) {
            FishingAccessibilityService.instance?.releaseScreen()
        } else {
            // Also clear any pending gesture if Android is still completing dispatch.
            FishingAccessibilityService.instance?.releaseScreen()
        }
    }

    private fun releaseCapture(stopProjection: Boolean) {
        handler.removeCallbacks(autoSafetyRelease)
        releaseAutomaticPress()
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
            Log.e("FishingDetector", "ปล่อย VirtualDisplay ไม่สำเร็จ", e)
        }
        virtualDisplay = null
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (e: Exception) {
            Log.e("FishingDetector", "ปิด ImageReader ไม่สำเร็จ", e)
        }
        imageReader = null
        val currentProjection = projection
        projection = null
        if (currentProjection != null) {
            try {
                currentProjection.unregisterCallback(projectionCallback)
            } catch (e: Exception) {
                Log.w("FishingDetector", "ยกเลิก callback ไม่สำเร็จ", e)
            }
            if (stopProjection) {
                try {
                    currentProjection.stop()
                } catch (e: Exception) {
                    Log.w("FishingDetector", "หยุด MediaProjection ไม่สำเร็จ", e)
                }
            }
        }
    }

    override fun onDestroy() {
        releaseAutomaticPress()
        releaseCapture(true)
        super.onDestroy()
    }

    private fun measureRadialOverlap(
        yellowMask: BooleanArray,
        width: Int,
        height: Int,
        step: Int,
        blue: CircleResult,
        centerX: Float,
        centerY: Float,
        minRadius: Float,
        maxRadius: Float,
        scaleX: Float,
        scaleY: Float
    ): RingEdgeResult {
        if (!blue.found || scaleX <= 0f || scaleY <= 0f ||
            maxRadius <= minRadius || maxRadius <= 0f
        ) {
            return RingEdgeResult(0f, 0f, 0f, 0, false, 0f, 0f, false)
        }

        // วงแหวนสีเหลืองของมินิเกมอยู่ด้านในวงควบคุมสีฟ้า
        // ห้ามเริ่มค้นหาจากรัศมีวงใน เพราะจะตัดวงเหลืองจริงทิ้ง
        // ค้นหาตั้งแต่ใกล้ศูนย์กลางจนถึงขอบวงควบคุมด้านนอก
        val searchMinRadius = 12f
        // รวมพิกเซลเป็นแถบรัศมีละ 6 px เพื่อรองรับการสุ่มภาพทุก 4 px
        val binSize = 6f
        val binCount = (maxRadius / binSize).toInt() + 2
        val histogram = IntArray(binCount)
        val sectorCounts = Array(binCount) { IntArray(8) }

        for (gy in 0 until height) {
            for (gx in 0 until width) {
                val index = gy * width + gx
                if (!yellowMask[index]) continue

                val sx = gx * step * scaleX
                val sy = gy * step * scaleY
                val dx = sx - centerX
                val dy = sy - centerY
                val radius = sqrt(dx * dx + dy * dy)
                if (radius < searchMinRadius || radius > maxRadius) continue

                val bin = (radius / binSize).toInt()
                if (bin !in histogram.indices) continue
                histogram[bin]++

                var angle = kotlin.math.atan2(dy, dx)
                if (angle < 0f) angle += (2f * Math.PI.toFloat())
                val sector = ((angle / (2f * Math.PI.toFloat())) * 8f)
                    .toInt().coerceIn(0, 7)
                sectorCounts[bin][sector]++
            }
        }

        var bestBin = -1
        var bestScore = 0
        for (bin in 1 until histogram.size - 1) {
            val score = histogram[bin - 1] + histogram[bin] + histogram[bin + 1]
            if (score > bestScore) {
                bestScore = score
                bestBin = bin
            }
        }

        if (bestBin < 0) {
            return RingEdgeResult(0f, 0f, 0f, 0, false, 0f, 0f, false)
        }

        val support = histogram[bestBin - 1] + histogram[bestBin] +
            histogram[bestBin + 1]
        val coveredSectors = (bestBin - 1..bestBin + 1)
            .filter { it in sectorCounts.indices }
            .flatMap { sectorCounts[it].indices.map { sector -> sectorCounts[it][sector] } }
        val activeSectors = (0 until 8).count { sector ->
            (bestBin - 1..bestBin + 1).any { bin ->
                bin in sectorCounts.indices && sectorCounts[bin][sector] > 0
            }
        }

        // วงแหวนต้องกระจายหลายทิศทาง เพื่อไม่ให้ไอคอนเหลืองก้อนเดียว
        // ถูกเข้าใจผิดว่าเป็นขอบวงจริง
        if (support < 10 || activeSectors < 5) {
            return RingEdgeResult(0f, 0f, 0f, 0, false, 0f, 0f, false)
        }

        val yellowRadius = bestBin * binSize
        val targetX = blue.centerX * scaleX
        val targetY = blue.centerY * scaleY
        val targetRadius = sqrt(
            (targetX - centerX) * (targetX - centerX) +
            (targetY - centerY) * (targetY - centerY)
        )
        val gap = targetRadius - yellowRadius
        val confidence = (activeSectors * 12 + support).coerceIn(0, 100)
        val tolerance = 6f
        val aligned = kotlin.math.abs(gap) <= tolerance

        return RingEdgeResult(
            blueInnerRadius = targetRadius,
            yellowOuterRadius = yellowRadius,
            gap = gap,
            confidence = confidence,
            valid = true,
            centerOffset = 0f,
            radiusDifference = gap,
            centered = aligned
        )
    }

    private fun calculateBlueMotion(
        circle: CircleResult,
        now: Long
    ): MotionResult {

        var vx = 0f
        var vy = 0f

        if (circle.found && hasPreviousBlue) {
            val dt = (now - previousBlueTime) / 1000f

            if (dt in 0.03f..1.5f) {
                vx = (circle.centerX - previousBlueX) / dt
                vy = (circle.centerY - previousBlueY) / dt
            }
        }

        if (circle.found) {
            previousBlueX = circle.centerX
            previousBlueY = circle.centerY
            previousBlueTime = now
            hasPreviousBlue = true
        } else {
            hasPreviousBlue = false
        }

        val speed = sqrt(vx * vx + vy * vy)

        return MotionResult(
            velocityX = vx,
            velocityY = vy,
            speed = speed,
            radiusSpeed = 0f,
            predictedX = circle.centerX + vx * predictionTime,
            predictedY = circle.centerY + vy * predictionTime,
            predictedRadius = circle.radius
        )
    }

    private fun calculateYellowMotion(
        circle: CircleResult,
        now: Long
    ): MotionResult {

        var vx = 0f
        var vy = 0f
        var radiusSpeed = 0f

        if (circle.found && hasPreviousYellow) {
            val dt = (now - previousYellowTime) / 1000f

            if (dt in 0.03f..1.5f) {
                val measuredVx = (circle.centerX - previousYellowX) / dt
                val measuredVy = (circle.centerY - previousYellowY) / dt
                val measuredSpeed = sqrt(
                    measuredVx * measuredVx + measuredVy * measuredVy
                )

                // ตัดการกระโดดของตำแหน่งที่ทำให้ความเร็วพุ่งผิดปกติ
                // อัปเดตจุดอ้างอิงเป็นเฟรมล่าสุด เพื่อให้กลับมาติดตามต่อได้
                if (measuredSpeed <= 500f) {
                    vx = measuredVx
                    vy = measuredVy
                    radiusSpeed =
                        (circle.radius - previousYellowRadius) / dt
                }
            }
        }

        if (circle.found) {
            previousYellowX = circle.centerX
            previousYellowY = circle.centerY
            previousYellowRadius = circle.radius
            previousYellowTime = now
            hasPreviousYellow = true
        } else {
            hasPreviousYellow = false
        }

        val speed = sqrt(vx * vx + vy * vy)
        val predictedRadius = (
            circle.radius + radiusSpeed * predictionTime
        ).coerceAtLeast(0f)

        return MotionResult(
            velocityX = vx,
            velocityY = vy,
            speed = speed,
            radiusSpeed = radiusSpeed,
            predictedX = circle.centerX + vx * predictionTime,
            predictedY = circle.centerY + vy * predictionTime,
            predictedRadius = predictedRadius
        )
    }

    private fun createNotification(message: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Screen capture", NotificationManager.IMPORTANCE_LOW)
            manager.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Slayer Auto Fishing")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(notificationId, createNotification(message))
    }

    // จุดที่ 2: โครงสร้างหลัง calculateYellowMotion ต้องเป็น findLargestGroup() ใหม่ ต่อด้วย createNotification()
    // ห้ามมีบล็อกเก่าที่ขึ้นต้นด้วย val visited = BooleanArray(mask.size) ค้างอยู่นอกฟังก์ชัน
    
private fun findMarkerGroup(
    mask: BooleanArray,
    width: Int,
    height: Int,
    step: Int,
    previousX: Float,
    previousY: Float,
    hasPrevious: Boolean
): CircleResult {
    // First pass: connected components for markers separated from the ring.
    val visited = BooleanArray(mask.size)
    val queue = IntArray(mask.size)
    var bestCount = 0
    var bestX = 0f
    var bestY = 0f
    var bestRadius = 0f
    var bestDistance = Float.MAX_VALUE
    var bestShapeScore = Float.NEGATIVE_INFINITY
    val maxJump = 120f

    for (start in mask.indices) {
        if (!mask[start] || visited[start]) continue
        var head = 0
        var tail = 0
        queue[tail++] = start
        visited[start] = true
        var count = 0
        var minX = width
        var maxX = 0
        var minY = height
        var maxY = 0
        var sumX = 0.0
        var sumY = 0.0

        while (head < tail) {
            val current = queue[head++]
            val gx = current % width
            val gy = current / width
            count++
            sumX += gx
            sumY += gy
            minX = minOf(minX, gx)
            maxX = maxOf(maxX, gx)
            minY = minOf(minY, gy)
            maxY = maxOf(maxY, gy)
            for (dy in -1..1) {
                val ny = gy + dy
                if (ny !in 0 until height) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = gx + dx
                    if (nx !in 0 until width) continue
                    val next = ny * width + nx
                    if (mask[next] && !visited[next]) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }
        }

        if (count < 5 || count > 2200) continue
        val boxWidth = (maxX - minX + 1) * step.toFloat()
        val boxHeight = (maxY - minY + 1) * step.toFloat()
        val largestSide = maxOf(boxWidth, boxHeight)
        val smallestSide = minOf(boxWidth, boxHeight)
        if (largestSide !in 8f..180f || smallestSide < 8f) continue
        if (largestSide / smallestSide > 5f) continue

        val centerX = (sumX / count * step).toFloat()
        val centerY = (sumY / count * step).toFloat()
        val dx = centerX - previousX
        val dy = centerY - previousY
        val distance = sqrt(dx * dx + dy * dy)
        if (hasPrevious && distance > maxJump) continue
        val boxCells = ((maxX - minX + 1) * (maxY - minY + 1)).coerceAtLeast(1)
        val fillRatio = count.toFloat() / boxCells
        val shapeScore = count * (0.35f + fillRatio)
        val better = if (hasPrevious) {
            distance < bestDistance || (distance == bestDistance && shapeScore > bestShapeScore)
        } else {
            shapeScore > bestShapeScore
        }
        if (better) {
            bestCount = count
            bestX = centerX
            bestY = centerY
            bestRadius = largestSide / 2f
            bestDistance = distance
            bestShapeScore = shapeScore
        }
    }

    if (bestCount >= 5) {
        return CircleResult(true, bestX, bestY, bestRadius, bestCount)
    }

    // Fallback: if the fish/hook touches its colored ring, the connected
    // component can become enormous. Find a dense local patch instead.
    val stride = width + 1
    val integral = IntArray((width + 1) * (height + 1))
    for (y in 0 until height) {
        var rowSum = 0
        for (x in 0 until width) {
            if (mask[y * width + x]) rowSum++
            integral[(y + 1) * stride + x + 1] =
                integral[y * stride + x + 1] + rowSum
        }
    }

    // Marker ที่เห็นในภาพจริงมีจุดสีไม่มากและอาจแตกเป็นหลายกลุ่ม
    // ใช้หน้าต่างเล็กลงและเกณฑ์ความหนาแน่นต่ำลง เพื่อไม่ทิ้ง marker ที่มีเพียง ~10-15 จุด
    val radius = 5
    val area = (radius * 2 + 1) * (radius * 2 + 1)
    var patchScore = Float.NEGATIVE_INFINITY
    var patchCount = 0
    var patchX = 0f
    var patchY = 0f
    var patchRadius = 0f
    var cy = radius
    while (cy < height - radius) {
        var cx = radius
        while (cx < width - radius) {
            val left = cx - radius
            val top = cy - radius
            val right = cx + radius + 1
            val bottom = cy + radius + 1
            val count = integral[bottom * stride + right] -
                integral[top * stride + right] -
                integral[bottom * stride + left] +
                integral[top * stride + left]
            if (count >= 5) {
                val density = count.toFloat() / area
                if (density >= 0.035f) {
                    val px = cx * step.toFloat()
                    val py = cy * step.toFloat()
                    val dx = px - previousX
                    val dy = py - previousY
                    val distance = sqrt(dx * dx + dy * dy)
                    if (!hasPrevious || distance <= maxJump) {
                        val score = density * 100f + count * 0.015f -
                            if (hasPrevious) distance * 0.12f else 0f
                        if (score > patchScore) {
                            // Use actual colored-pixel centroid and bounds, not
                            // the fixed center/radius of the scan window.
                            var sumX = 0.0
                            var sumY = 0.0
                            var minX = width
                            var maxX = -1
                            var minY = height
                            var maxY = -1
                            for (yy in top until bottom) {
                                for (xx in left until right) {
                                    if (mask[yy * width + xx]) {
                                        sumX += xx
                                        sumY += yy
                                        minX = minOf(minX, xx)
                                        maxX = maxOf(maxX, xx)
                                        minY = minOf(minY, yy)
                                        maxY = maxOf(maxY, yy)
                                    }
                                }
                            }
                            patchScore = score
                            patchCount = count
                            patchX = (sumX / count * step).toFloat()
                            patchY = (sumY / count * step).toFloat()
                            val spanX = (maxX - minX + 1) * step.toFloat()
                            val spanY = (maxY - minY + 1) * step.toFloat()
                            patchRadius = maxOf(spanX, spanY) / 2f
                        }
                    }
                }
            }
            cx += 2
        }
        cy += 2
    }

    if (patchCount >= 5) {
        return CircleResult(true, patchX, patchY, patchRadius, patchCount)
    }
    return CircleResult(
        false,
        if (hasPrevious) previousX else 0f,
        if (hasPrevious) previousY else 0f,
        0f,
        0
    )
}

private fun findLargestGroup(
    mask: BooleanArray,
    width: Int,
    height: Int,
    step: Int,
    previousX: Float,
    previousY: Float,
    hasPrevious: Boolean
): CircleResult {

    val visited = BooleanArray(mask.size)
    val queue = IntArray(mask.size)

    var bestSize = 0
    var bestMinX = 0
    var bestMaxX = 0
    var bestMinY = 0
    var bestMaxY = 0
    var bestSumX = 0.0
    var bestSumY = 0.0
    var bestDistanceSquared = Float.MAX_VALUE

    val maxJump = 260f
    val maxJumpSquared = maxJump * maxJump

    for (start in mask.indices) {
        if (!mask[start] || visited[start]) continue

        var head = 0
        var tail = 0

        queue[tail++] = start
        visited[start] = true

        var count = 0
        var minX = width
        var maxX = 0
        var minY = height
        var maxY = 0
        var sumX = 0.0
        var sumY = 0.0

        while (head < tail) {
            val current = queue[head++]
            val gx = current % width
            val gy = current / width

            count++
            sumX += gx
            sumY += gy

            minX = minOf(minX, gx)
            maxX = maxOf(maxX, gx)
            minY = minOf(minY, gy)
            maxY = maxOf(maxY, gy)

            for (dy in -1..1) {
                val ny = gy + dy
                if (ny !in 0 until height) continue

                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue

                    val nx = gx + dx
                    if (nx !in 0 until width) continue

                    val next = ny * width + nx

                    if (mask[next] && !visited[next]) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }
        }

        if (count < 5) continue

        val centerX = (sumX / count * step).toFloat()
        val centerY = (sumY / count * step).toFloat()

        val dx = centerX - previousX
        val dy = centerY - previousY
        val distanceSquared = dx * dx + dy * dy

        if (hasPrevious) {
            if (distanceSquared > maxJumpSquared) continue

            if (distanceSquared < bestDistanceSquared) {
                bestDistanceSquared = distanceSquared
            } else {
                continue
            }
        } else {
            if (count <= bestSize) continue
        }

        bestSize = count
        bestMinX = minX
        bestMaxX = maxX
        bestMinY = minY
        bestMaxY = maxY
        bestSumX = sumX
        bestSumY = sumY
    }

    if (bestSize < 5) {
        return CircleResult(
            found = false,
            centerX = if (hasPrevious) previousX else 0f,
            centerY = if (hasPrevious) previousY else 0f,
            radius = 0f,
            pixels = 0
        )
    }

    val centerX = (bestSumX / bestSize * step).toFloat()
    val centerY = (bestSumY / bestSize * step).toFloat()

    val spanW = (bestMaxX - bestMinX + 1) * step.toFloat()
    val spanH = (bestMaxY - bestMinY + 1) * step.toFloat()
    val radius = maxOf(spanW, spanH) / 2f

    return CircleResult(
        found = true,
        centerX = centerX,
        centerY = centerY,
        radius = radius,
        pixels = bestSize
    )
}

}
