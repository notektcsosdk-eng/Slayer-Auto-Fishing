
package com.example.slayerautofishing

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var detectionStatus: TextView

    private val captureRequestCode = 1001
    private val handler = Handler(Looper.getMainLooper())

    private val refreshResults = object : Runnable {
        override fun run() {
            if (::detectionStatus.isInitialized) {
                val prefs = getSharedPreferences(
                    "fishing_detection",
                    Context.MODE_PRIVATE
                )

                val blue = prefs.getInt("blue_count", 0)
                val yellow = prefs.getInt("yellow_count", 0)

                detectionStatus.text =
                    "ผลตรวจจับล่าสุด\n\n" +
                    "🔵 สีฟ้า: $blue จุด\n" +
                    "🟡 สีเหลือง: $yellow จุด\n\n" +
                    "อัปเดตจากระบบจับภาพ"
            }

            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }

        val title = TextView(this).apply {
            text = "Slayer Auto Fishing"
            textSize = 24f
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        detectionStatus = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
            text = "กำลังรอข้อมูลตรวจจับ..."
        }

        val accessibilityButton = Button(this).apply {
            text = "เปิดการช่วยเหลือพิเศษ"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                )
            }
        }

        val captureButton = Button(this).apply {
            text = "อนุญาตจับภาพหน้าจอ"
            setOnClickListener {
                val manager = getSystemService(
                    Context.MEDIA_PROJECTION_SERVICE
                ) as MediaProjectionManager

                startActivityForResult(
                    manager.createScreenCaptureIntent(),
                    captureRequestCode
                )
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(detectionStatus)
        layout.addView(accessibilityButton)
        layout.addView(captureButton)

        setContentView(layout)
        updateStatus()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == captureRequestCode) {
            if (resultCode == RESULT_OK && data != null) {
                val serviceIntent = Intent(
                    this,
                    ScreenCaptureService::class.java
                ).apply {
                    putExtra("resultCode", resultCode)
                    putExtra("data", data)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }

                status.text = "ได้รับอนุญาตจับภาพหน้าจอแล้ว"
            } else {
                status.text = "ยังไม่ได้อนุญาตจับภาพหน้าจอ"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            updateStatus()
            handler.post(refreshResults)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refreshResults)
        super.onPause()
    }

    private fun updateStatus() {
        val component = ComponentName(
            this,
            FishingAccessibilityService::class.java
        )

        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()

        val enabled = enabledServices.split(':').any {
            it.equals(
                component.flattenToString(),
                ignoreCase = true
            )
        }

        status.text = if (enabled) {
            "สถานะ: เปิดสิทธิ์การช่วยเหลือพิเศษแล้ว"
        } else {
            "สถานะ: ยังไม่ได้เปิดสิทธิ์การช่วยเหลือพิเศษ"
        }
    }
}
