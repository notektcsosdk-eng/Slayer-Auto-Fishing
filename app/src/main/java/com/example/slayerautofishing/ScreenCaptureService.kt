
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
                releaseCapture(false)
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

            projection = manager.getMediaProjection(
                resultCode,
                data
            )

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
            blueMask,
            gridWidth,
            gridHeight,
            step
        )

        val yellowCircle = findLargestGroup(
            yellowMask,
            gridWidth,
            gridHeight,
            step
        )

        val blueMotion = calculateBlueMotion(
            blueCircle,
            now
        )

        val yellowMotion = calculateYellowMotion(
            yellowCircle,
            now
        )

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

            .putLong("last_analysis_time", now)
            .apply()

        Log.i(
            "FishingDetector",
            "ฟ้า speed=${blueMotion.speed} " +
            "คาดการณ์=${blueMotion.predictedX},${blueMotion.predictedY} | " +
            "เหลือง speed=${yellowMotion.speed} " +
            "ขนาดเปลี่ยน=${yellowMotion.radiusSpeed}"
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

            updateNotification("$blueText | $yellowText")
        }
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

        val speed = kotlin.math.sqrt(vx * vx + vy * vy)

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

        val speed = kotlin.math.sqrt(vx * vx + vy * vy)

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

        val centerX =
            (bestSumX.toFloat() / bestSize) * step

        val centerY =
            (bestSumY.toFloat() / bestSize) * step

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

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
        } else {
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("Slayer Auto Fishing")
            .setContentText(message)
            .setStyle(
                Notification.BigTextStyle().bigText(message)
            )
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(notificationId, buildNotification(message))
    }

    private fun releaseCapture(stopProjection: Boolean) {
        imageReader?.setOnImageAvailableListener(null, null)

        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        val currentProjection = projection
        projection = null

        if (currentProjection != null) {
            if (stopProjection) {
                currentProjection.stop()
            } else {
                currentProjection.unregisterCallback(
                    projectionCallback
                )
            }
        }
    }

    override fun onDestroy() {
        releaseCapture(true)
        super.onDestroy()
    }
}
