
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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.max
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val handler = Handler(Looper.getMainLooper())
    private var lastAnalysisTime = 0L
    private var lastNotificationTime = 0L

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

            val metrics = resources.displayMetrics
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
                releaseCapture(true)
                stopSelf()
            }

        } catch (e: Exception) {
            Log.e("FishingDetector", "เริ่มจับภาพไม่สำเร็จ", e)
            releaseCapture(true)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun analyzeImage(image: Image) {
        val now = SystemClock.elapsedRealtime()

        if (now - lastAnalysisTime < 200) return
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

        var blueCount = 0
        var yellowCount = 0

        for (gy in 0 until gridHeight) {
            val y = gy * step

            for (gx in 0 until gridWidth) {
                val x = gx * step
                val index = y * rowStride + x * pixelStride

                if (index + 2 >= buffer.limit()) continue

                val red = buffer.get(index).toInt() and 0xFF
                val green = buffer.get(index + 1).toInt() and 0xFF
                val blue = buffer.get(index + 2).toInt() and 0xFF

                val position = gy * gridWidth + gx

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
            blueMask, gridWidth, gridHeight, step
        )

        val yellowCircle = findLargestGroup(
            yellowMask, gridWidth, gridHeight, step
        )

        val edgeResult = measureRingEdges(
            blueMask,
            yellowMask,
            gridWidth,
            gridHeight,
            step,
            blueCircle,
            yellowCircle
        )

        val blueMotion = calculateBlueMotion(blueCircle, now)
        val yellowMotion = calculateYellowMotion(yellowCircle, now)

        val prefs = getSharedPreferences(
            "fishing_detection",
            MODE_PRIVATE
        )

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

        Log.i(
            "FishingDetector",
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

            updateNotification("$blueText | $yellowText | $edgeText")
        }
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

        // ใช้จุดกึ่งกลางของวงทั้งสองเป็นจุดเริ่มวัด
        val centerX = (blue.centerX + yellow.centerX) / 2f
        val centerY = (blue.centerY + yellow.centerY) / 2f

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

            var blueStart = -1f
            var blueLength = 0
            var yellowEnd = -1f
            var yellowLength = 0

            var foundBlue = false
            var foundYellow = false

            while (radius <= maxRadius) {
                val px = centerX + dx * radius
                val py = centerY + dy * radius

                val gx = (px / step).toInt()
                val gy = (py / step).toInt()

                if (gx !in 0 until width ||
                    gy !in 0 until height) {
                    radius += step.toFloat()
                    continue
                }

                val index = gy * width + gx

                if (!foundBlue) {
                    if (blueMask[index]) {
                        if (blueLength == 0) {
                            blueStart = radius
                        }
                        blueLength++
                    } else {
                        if (blueLength >= 2) {
                            blueInnerValues.add(blueStart)
                            foundBlue = true
                        }
                        blueLength = 0
                    }
                }

                if (!foundYellow) {
                    if (yellowMask[index]) {
                        yellowLength++
                        yellowEnd = radius
                    } else {
                        if (yellowLength >= 2) {
                            yellowOuterValues.add(yellowEnd)
                            foundYellow = true
                        }
                        yellowLength = 0
                    }
                }

                radius += step.toFloat()
            }

            if (!foundBlue && blueLength >= 2) {
                blueInnerValues.add(blueStart)
            }

            if (!foundYellow && yellowLength >= 2) {
                yellowOuterValues.add(yellowEnd)
            }
        }

        fun median(values: List<Float>): Float {
            if (values.isEmpty()) return 0f
            val sorted = values.sorted()
            return sorted[sorted.size / 2]
        }

        val blueInner = median(blueInnerValues)
        val yellowOuter = median(yellowOuterValues)

        val matchedRays = min(
            blueInnerValues.size,
            yellowOuterValues.size
        )

        val rawConfidence = matchedRays * 100 / 360

        // ตรวจลำดับขนาด: วงเหลืองต้องอยู่ด้านในวงฟ้า
        val correctOrder =
            blueInner > 0f &&
            yellowOuter > 0f &&
            yellowOuter < blueInner

        // ถ้าศูนย์กลางสองวงห่างกันมาก ไม่ยอมรับผลวัด
        val centerDistance = sqrt(
            (blue.centerX - yellow.centerX) *
            (blue.centerX - yellow.centerX) +
            (blue.centerY - yellow.centerY) *
            (blue.centerY - yellow.centerY)
        )

        val centersClose =
            centerDistance < max(24f, blue.radius * 0.25f)

        val valid =
            blueInnerValues.size >= 30 &&
            yellowOuterValues.size >= 30 &&
            correctOrder &&
            centersClose

        val confidence = if (valid) {
            rawConfidence
        } else {
            0
        }

        return RingEdgeResult(
            blueInnerRadius = blueInner,
            yellowOuterRadius = yellowOuter,
            gap = if (valid) blueInner - yellowOuter else 0f,
            confidence = confidence,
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
        step: Int
    ): CircleResult {

        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)

        var bestSize = 0
        var bestSumX = 0L
        var bestSumY = 0L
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
            var sumX = 0L
            var sumY = 0L

            var minX = width
            var maxX = 0
            var minY = height
            var maxY = 0

            while (head < tail) {
                val current = queue[head++]
                val x = current % width
                val y = current / width

                count++
                sumX += x
                sumY += y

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
                            ny !in 0 until height) continue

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
                bestSumX = sumX
                bestSumY = sumY
                bestMinX = minX
                bestMaxX = maxX
                bestMinY = minY
                bestMaxY = maxY
            }
        }

        if (bestSize < 3) {
            return CircleResult(false, 0f, 0f, 0f, bestSize)
        }

        // ใช้จุดกึ่งกลางกรอบของกลุ่มสี แทนค่าเฉลี่ยจุดสี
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
        releaseCapture(true)
        super.onDestroy()
    }
}
