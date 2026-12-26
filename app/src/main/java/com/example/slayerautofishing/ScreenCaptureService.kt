
package com.example.slayerautofishing

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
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

    // ระบบกดอัตโนมัติยังปิดไว้
    private var autoPressing = false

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
        val valid: Boolean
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

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                releaseAutomaticPress()
                releaseCapture(true)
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

            createNotification("กำลังอ่านภาพหน้าจอ")

            val manager = getSystemService(
                MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(resultCode, data)

            val metrics = DisplayMetrics()
val windowManager =
    getSystemService(WINDOW_SERVICE) as WindowManager

@Suppress("DEPRECATION")
windowManager.defaultDisplay.getRealMetrics(metrics)

val width = metrics.widthPixels
val height = metrics.heightPixels
val density = metrics.densityDpi

            imageReader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2
            )

            projection?.registerCallback(
                projectionCallback,
                handler
            )

            imageReader?.setOnImageAvailableListener(
                { reader ->
                    val image = reader.acquireLatestImage()

                    if (image != null) {
                        try {
                            analyzeImage(image)
                        } catch (e: Exception) {
                            Log.e(
                                "FishingDetector",
                                "อ่านภาพไม่สำเร็จ",
                                e
                            )
                            releaseAutomaticPress()
                        } finally {
                            image.close()
                        }
                    }
                },
                handler
            )

            virtualDisplay = projection?.createVirtualDisplay(
                "SlayerAutoFishing",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                handler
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

        if (now - lastAnalysisTime < 50) return
        lastAnalysisTime = now

        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val step = 4
        val gridWidth = (image.width + step - 1) / step
        val gridHeight = (image.height + step - 1) / step
        val total = gridWidth * gridHeight

        val blueMask = BooleanArray(total)
        val yellowMask = BooleanArray(total)

        // อ่านค่าตำแหน่งและขนาดวงแหวน
        val prefs = getSharedPreferences(
            "fishing_detection",
            MODE_PRIVATE
        )

        val ringEnabled = prefs.getBoolean("ring_enabled", false)
        val ringScreenWidth = prefs.getInt("ring_screen_width", 0)
        val ringScreenHeight = prefs.getInt("ring_screen_height", 0)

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

        for (gy in 0 until gridHeight) {
            val y = gy * step

            for (gx in 0 until gridWidth) {
                val x = gx * step
                val position = gy * gridWidth + gx

                // ถ้าไม่มีข้อมูลวงแหวน จะไม่ตรวจจับ
                if (!ringReady) continue

                val screenX = x * scaleX
                val screenY = y * scaleY

                val dx = screenX - ringCenterX
                val dy = screenY - ringCenterY
                val distanceSquared = dx * dx + dy * dy

                // ตรวจเฉพาะพื้นที่ระหว่างวงในและวงนอก
                val inDetectionZone =
                    distanceSquared >= innerSquared &&
                    distanceSquared <= outerSquared

                if (!inDetectionZone) continue

                val index = y * rowStride + x * pixelStride

                if (index + 2 >= buffer.limit()) continue

                val red = buffer.get(index).toInt() and 0xFF
                val green = buffer.get(index + 1).toInt() and 0xFF
                val blue = buffer.get(index + 2).toInt() and 0xFF

                val isBlue =
                    blue > 110 &&
                    blue > red * 1.25 &&
                    blue > green * 1.05

                val isYellow =
                    red > 150 &&
                    green > 110 &&
                    blue < 130 &&
                    red > blue * 1.4

                if (isBlue) {
                    blueMask[position] = true
                    blueCount++
                }

                if (isYellow) {
                    yellowMask[position] = true
                    yellowCount++
                }
            }
        }

val blueCircle = findLargestGroup(
    blueMask,
    gridWidth,
    gridHeight,
    step,
    previousBlueX,
    previousBlueY,
    hasPreviousBlue
)

val yellowCircle = findLargestGroup(
    yellowMask,
    gridWidth,
    gridHeight,
    step,
    previousYellowX,
    previousYellowY,
    hasPreviousYellow
) 

        val blueMotion = calculateBlueMotion(blueCircle, now)
        val yellowMotion = calculateYellowMotion(yellowCircle, now)

        prefs.edit()
            .putInt("blue_count", blueCount)
            .putInt("yellow_count", yellowCount)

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

            .putLong("last_analysis_time", now)
            .apply()

        // บังคับปิดระบบกดอัตโนมัติ
        updateAutomaticPress(
            edgeResult,
            yellowCircle,
            false
        )

        Log.i(
            "FishingDetector",
            "วงแหวนพร้อม=$ringReady " +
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
        enabled: Boolean
    ) {
        if (!enabled ||
            !edge.valid ||
            edge.confidence < 70 ||
            !yellow.found
        ) {
            releaseAutomaticPress()
            return
        }

        val accessibility = FishingAccessibilityService.instance

        if (accessibility == null) {
            releaseAutomaticPress()
            return
        }

        handler.removeCallbacks(autoSafetyRelease)
        handler.postDelayed(autoSafetyRelease, 700L)

        if (edge.gap > 18f && !autoPressing) {
            accessibility.holdScreen(
                yellow.centerX,
                yellow.centerY
            )

            autoPressing = true
            Log.i("AutoFishing", "เริ่มกดค้าง gap=${edge.gap}")

        } else if (edge.gap <= 8f && autoPressing) {
            accessibility.releaseScreen()
            autoPressing = false
            Log.i("AutoFishing", "ปล่อยนิ้ว gap=${edge.gap}")
        }
    }

    private fun releaseAutomaticPress() {
        handler.removeCallbacks(autoSafetyRelease)
        FishingAccessibilityService.instance?.releaseScreen()
        autoPressing = false
    }

    private fun measureRingEdges(
        blueMask: BooleanArray,
        yellowMask: BooleanArray,
        width: Int,
        height: Int,
        step: Int,
        blue: CircleResult,
        yellow: CircleResult
    ): RingEdgeResult {

        if (!blue.found || !yellow.found) {
            return RingEdgeResult(0f, 0f, 0f, 0, false)
        }

        val centerX = yellow.centerX
        val centerY = yellow.centerY

        val blueInnerValues = mutableListOf<Float>()
        val yellowOuterValues = mutableListOf<Float>()

        val screenWidth = width * step
        val screenHeight = height * step
        val maxRadius = min(screenWidth, screenHeight) / 2f

        for (angle in 0 until 360) {
            val radians = Math.toRadians(angle.toDouble())
            val dx = cos(radians).toFloat()
            val dy = sin(radians).toFloat()

            var radius = 8f

            var yellowRun = 0
            var yellowEnd = -1f
            var yellowFound = false

            var blueRun = 0
            var blueStart = -1f
            var blueFound = false

            while (radius <= maxRadius) {
                val px = centerX + dx * radius
                val py = centerY + dy * radius

                val gx = (px / step).toInt()
                val gy = (py / step).toInt()

                if (gx !in 0 until width || gy !in 0 until height) {
                    radius += step.toFloat()
                    continue
                }

                val index = gy * width + gx

                if (!yellowFound) {
                    if (yellowMask[index]) {
                        yellowRun++
                        yellowEnd = radius
                    } else {
                        if (yellowRun >= 2) {
                            yellowFound = true
                        }
                        yellowRun = 0
                    }
                } else if (!blueFound) {
                    if (blueMask[index]) {
                        if (blueRun == 0) {
                            blueStart = radius
                        }
                        blueRun++
                    } else {
                        if (blueRun >= 2) {
                            blueFound = true
                        }
                        blueRun = 0
                    }
                }

                if (yellowFound && blueFound) break

                radius += step.toFloat()
            }

            if (!yellowFound && yellowRun >= 2) {
                yellowFound = true
            }

            if (!blueFound && blueRun >= 2) {
                blueFound = true
            }

            if (yellowFound && blueFound &&
                yellowEnd > 0f && blueStart > 0f &&
                blueStart >= yellowEnd
            ) {
                yellowOuterValues.add(yellowEnd)
                blueInnerValues.add(blueStart)
            }
        }

        fun median(values: List<Float>): Float {
            if (values.isEmpty()) return 0f
            val sorted = values.sorted()
            return sorted[sorted.size / 2]
        }

        val matchedRays = min(
            blueInnerValues.size,
            yellowOuterValues.size
        )

        val blueInner = median(blueInnerValues)
        val yellowOuter = median(yellowOuterValues)

        val confidence = matchedRays * 100 / 360

        val valid =
            matchedRays >= 30 &&
            blueInner > 0f &&
            yellowOuter > 0f &&
            blueInner >= yellowOuter

        return RingEdgeResult(
            blueInnerRadius = blueInner,
            yellowOuterRadius = yellowOuter,
            gap = if (valid) blueInner - yellowOuter else 0f,
            confidence = if (valid) confidence else 0,
            valid = valid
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
                vx = (circle.centerX - previousYellowX) / dt
                vy = (circle.centerY - previousYellowY) / dt
                radiusSpeed =
                    (circle.radius - previousYellowRadius) / dt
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

    
private fun findLargestGroup(
    mask: BooleanArray,
    width: Int,
    height: Int,
    step: Int,
    previousX: Float,
    previousY: Float,
    tracking: Boolean
): CircleResult {

    val visited = BooleanArray(mask.size)
    val queue = IntArray(mask.size)

    var bestSize = 0
    var bestMinX = 0
    var bestMaxX = 0
    var bestMinY = 0
    var bestMaxY = 0

    val maxJump = 180f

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

        while (head < tail) {
            val current = queue[head++]
            val x = current % width
            val y = current / width

            count++

            minX = minOf(minX, x)
            maxX = maxOf(maxX, x)
            minY = minOf(minY, y)
            maxY = maxOf(maxY, y)

            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue

                    val nx = x + dx
                    val ny = y + dy

                    if (nx !in 0 until width ||
                        ny !in 0 until height
                    ) continue

                    val next = ny * width + nx

                    if (mask[next] && !visited[next]) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }
        }

        if (count < 3) continue

        val centerX = ((minX + maxX) / 2f) * step
        val centerY = ((minY + maxY) / 2f) * step

        if (tracking) {
            val dx = centerX - previousX
            val dy = centerY - previousY
            val distance = sqrt(dx * dx + dy * dy)

            if (distance > maxJump) continue
        }

        if (count > bestSize) {
            bestSize = count
            bestMinX = minX
            bestMaxX = maxX
            bestMinY = minY
            bestMaxY = maxY
        }
    }

    if (bestSize < 3) {
        return CircleResult(
            false, 0f, 0f, 0f, bestSize
        )
    }

    val centerX = ((bestMinX + bestMaxX) / 2f) * step
    val centerY = ((bestMinY + bestMaxY) / 2f) * step

    val boxWidth = (bestMaxX - bestMinX + 1) * step
    val boxHeight = (bestMaxY - bestMinY + 1) * step

    val radius = (boxWidth + boxHeight) / 4f

    return CircleResult(
        true,
        centerX,
        centerY,
        radius,
        bestSize
    )
}


        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)

        var bestSize = 0
        var bestMinX = 0
        var bestMaxX = 0
        var bestMinY = 0
        var bestMaxY = 0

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

            while (head < tail) {
                val current = queue[head++]
                val x = current % width
                val y = current / width

                count++

                minX = minOf(minX, x)
                maxX = maxOf(maxX, x)
                minY = minOf(minY, y)
                maxY = maxOf(maxY, y)

                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue

                        val nx = x + dx
                        val ny = y + dy

                        if (nx !in 0 until width ||
                            ny !in 0 until height
                        ) continue

                        val next = ny * width + nx

                        if (mask[next] && !visited[next]) {
                            visited[next] = true
                            queue[tail++] = next
                        }
                    }
                }
            }

            if (count > bestSize) {
                bestSize = count
                bestMinX = minX
                bestMaxX = maxX
                bestMinY = minY
                bestMaxY = maxY
            }
        }

        if (bestSize < 3) {
            return CircleResult(false, 0f, 0f, 0f, bestSize)
        }

        val centerX = ((bestMinX + bestMaxX) / 2f) * step
        val centerY = ((bestMinY + bestMaxY) / 2f) * step

        val boxWidth = (bestMaxX - bestMinX + 1) * step
        val boxHeight = (bestMaxY - bestMinY + 1) * step
        val radius = (boxWidth + boxHeight) / 4f

        return CircleResult(
            true,
            centerX,
            centerY,
            radius,
            bestSize
        )
    }

    private fun createNotification(message: String) {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                channelId,
                "Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val notification = buildNotification(message)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun updateNotification(message: String) {
        val notification = buildNotification(message)

        getSystemService(NotificationManager::class.java)
            .notify(notificationId, notification)
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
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

    private fun releaseCapture(removeNotification: Boolean) {
        try {
            virtualDisplay?.release()
            virtualDisplay = null

            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
            imageReader = null

            projection?.unregisterCallback(projectionCallback)
            projection?.stop()
            projection = null

            if (removeNotification) {
                if (Build.VERSION.SDK_INT >= 24) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            }
        } catch (e: Exception) {
            Log.e("FishingDetector", "ปิดระบบจับภาพไม่สำเร็จ", e)
        }
    }

    override fun onDestroy() {
        releaseAutomaticPress()
        releaseCapture(true)
        super.onDestroy()
    }
}
