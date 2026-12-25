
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

            createNotification("กำลังเริ่มอ่านภาพหน้าจอ")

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
            Log.e(
                "FishingDetector",
                "เริ่มจับภาพไม่สำเร็จ",
                e
            )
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

        var blueCount = 0
        var yellowCount = 0

        for (y in 0 until image.height step 6) {
            for (x in 0 until image.width step 6) {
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

                if (isBlue) blueCount++
                if (isYellow) yellowCount++
            }
        }

        // ส่งผลตรวจจับไปแสดงในหน้าแอป
        getSharedPreferences(
            "fishing_detection",
            MODE_PRIVATE
        ).edit()
            .putInt("blue_count", blueCount)
            .putInt("yellow_count", yellowCount)
            .apply()

        Log.i(
            "FishingDetector",
            "ฟ้า=$blueCount จุด, เหลือง=$yellowCount จุด"
        )

        if (now - lastNotificationTime >= 1000) {
            lastNotificationTime = now

            val blueText =
                if (blueCount > 0) "พบ $blueCount จุด"
                else "ไม่พบ"

            val yellowText =
                if (yellowCount > 0) "พบ $yellowCount จุด"
                else "ไม่พบ"

            updateNotification(
                "ฟ้า: $blueText | เหลือง: $yellowText"
            )
        }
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
        val notification = buildNotification(message)

        getSystemService(NotificationManager::class.java)
            .notify(notificationId, notification)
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
