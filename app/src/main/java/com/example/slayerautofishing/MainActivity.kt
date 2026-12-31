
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
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var detectionStatus: TextView
    private lateinit var autoStatus: TextView
    private lateinit var autoButton: Button
    private var selectedPanel = "overview"

    private val captureRequestCode = 1001
    private val handler = Handler(Looper.getMainLooper())

    private val prefs by lazy {
        getSharedPreferences("fishing_detection", Context.MODE_PRIVATE)
    }

    private val refreshResults = object : Runnable {
        override fun run() {
            if (::detectionStatus.isInitialized) {
                val blueCount = prefs.getInt("blue_count", 0)
                val yellowCount = prefs.getInt("yellow_count", 0)
                val yellowScreenCount = prefs.getInt("yellow_screen_count", 0)
                val blueScreenCount = prefs.getInt("blue_screen_count", 0)
                val blueFound = prefs.getBoolean("blue_found", false)
                val yellowFound = prefs.getBoolean("yellow_found", false)
                val blueX = prefs.getFloat("blue_center_x", 0f)
                val blueY = prefs.getFloat("blue_center_y", 0f)
                val blueRadius = prefs.getFloat("blue_radius", 0f)

                val yellowX = prefs.getFloat("yellow_center_x", 0f)
                val yellowY = prefs.getFloat("yellow_center_y", 0f)
                val yellowRadius = prefs.getFloat("yellow_radius", 0f)
                val blueVelocityX = prefs.getFloat("blue_velocity_x", 0f)
                val blueVelocityY = prefs.getFloat("blue_velocity_y", 0f)
                val blueSpeed = prefs.getFloat("blue_speed", 0f)
                val bluePredictedX = prefs.getFloat("blue_predicted_x", 0f)
                val bluePredictedY = prefs.getFloat("blue_predicted_y", 0f)
                val yellowVelocityX = prefs.getFloat("yellow_velocity_x", 0f)
                val yellowVelocityY = prefs.getFloat("yellow_velocity_y", 0f)
                val yellowSpeed = prefs.getFloat("yellow_speed", 0f)
                val yellowRadiusSpeed = prefs.getFloat("yellow_radius_speed", 0f)
                val yellowPredictedX = prefs.getFloat("yellow_predicted_x", 0f)
                val yellowPredictedY = prefs.getFloat("yellow_predicted_y", 0f)
                val yellowPredictedRadius =
                    prefs.getFloat("yellow_predicted_radius", 0f)
                val blueInnerRadius = prefs.getFloat("blue_inner_radius", 0f)
                val yellowOuterRadius = prefs.getFloat("yellow_outer_radius", 0f)
                val edgeGap = prefs.getFloat("edge_gap", 0f)
                val edgeConfidence = prefs.getInt("edge_confidence", 0)
                val edgeValid = prefs.getBoolean("edge_valid", false)
                val centerOffset = prefs.getFloat("circle_center_offset", 0f)
                val radiusDifference = prefs.getFloat("circle_radius_difference", 0f)
                val circlesCentered = prefs.getBoolean("circles_centered", false)
                val motionCount = prefs.getInt("motion_count", 0)
                val motionTargetCount = prefs.getInt("motion_target_count", 0)
                val motionFound = prefs.getBoolean("motion_found", false)
                val motionX = prefs.getFloat("motion_center_x", 0f)
                val motionY = prefs.getFloat("motion_center_y", 0f)
                val motionRadius = prefs.getFloat("motion_radius", 0f)
                val autoTouchX = prefs.getFloat("auto_touch_x", 0f)
                val autoTouchY = prefs.getFloat("auto_touch_y", 0f)
                val autoTouchValid = prefs.getBoolean("auto_touch_point_valid", false)
                val roundEvent = prefs.getString("round_event", "WAITING") ?: "WAITING"
                val roundEventText = when (roundEvent) {
                    "TRACKING" -> "กำลังติดตามรอบตกปลา"
                    "TRANSITION_CANDIDATE" -> "พบสัญญาณเปลี่ยนรอบ (ยังไม่ยืนยันว่าตกได้)"
                    else -> "รอพบเป้าหมายให้คงที่"
                }

                detectionStatus.text = when (selectedPanel) {
                    "ring" ->
                        "รายละเอียดวงแหวน\\n\\n" +
                        "🔵 วงกลมสีฟ้า: ${if (blueFound) "พบ" else "ไม่พบ"}\\n" +
                        "ตำแหน่ง X: ${blueX.toInt()}  Y: ${blueY.toInt()}\\n" +
                        "รัศมี: ${blueRadius.toInt()} px\\n" +
                        "ความเร็ว X/Y: ${blueVelocityX.toInt()} / ${blueVelocityY.toInt()} px/s\\n" +
                        "ความเร็วรวม: ${blueSpeed.toInt()} px/s\\n\\n" +
                        "🟡 วงกลมสีเหลือง: ${if (yellowFound) "พบ" else "ไม่พบ"}\\n" +
                        "ตำแหน่ง X: ${yellowX.toInt()}  Y: ${yellowY.toInt()}\\n" +
                        "รัศมี: ${yellowRadius.toInt()} px\\n" +
                        "ความเร็ว X/Y: ${yellowVelocityX.toInt()} / ${yellowVelocityY.toInt()} px/s\\n" +
                        "ความเร็วรวม: ${yellowSpeed.toInt()} px/s\\n" +
                        "ความเร็วการขยายวง: ${yellowRadiusSpeed.toInt()} px/s\\n" +
                        "ตำแหน่งคาดการณ์: X ${yellowPredictedX.toInt()}  Y ${yellowPredictedY.toInt()}\\n" +
                        "รัศมีคาดการณ์: ${yellowPredictedRadius.toInt()} px\\n\\n" +
                        "========== การเทียบวงกลม ==========\\n" +
                        "ระยะเป้าหมายจากจุดศูนย์กลาง: ${if (edgeValid) "${blueInnerRadius.toInt()} px" else "ยังวัดไม่ได้"}\\n" +
                        "รัศมีวงเหลือง: ${if (edgeValid) "${yellowOuterRadius.toInt()} px" else "ยังวัดไม่ได้"}\\n" +
                        "ช่องว่างถึงเป้าหมาย (บวก=เหลืองยังไม่ถึง): ${if (edgeValid) "${edgeGap.toInt()} px" else "ยังวัดไม่ได้"}\\n" +
                        "ส่วนต่างระยะเป้าหมายกับรัศมีเหลือง: ${if (edgeValid) "${radiusDifference.toInt()} px" else "ยังวัดไม่ได้"}\\n" +
                        "คะแนนจัดแนว: ${if (edgeValid) "$edgeConfidence/100" else "ยังวัดไม่ได้"}\\n" +
                        "สถานะ: ${if (!edgeValid) "ยังวัดขอบวงเหลืองไม่ชัด" else if (circlesCentered) "ขอบวงเหลืองถึงเป้าหมายแล้ว" else if (edgeGap > 0f) "วงเหลืองยังขยายไม่ถึงเป้าหมาย" else "วงเหลืองเลยเป้าหมายแล้ว"}"

                    "motion" ->
                        "การตรวจจับการเคลื่อนไหว\\n\\n" +
                        "จุดที่เปลี่ยนแปลงทั้งหมดในวง: $motionCount\\n" +
                        "จุดเคลื่อนไหวใกล้วงเหลือง: $motionTargetCount\\n" +
                        "พบกลุ่มเคลื่อนไหวของวงเหลือง: ${if (motionFound) "พบ" else "ไม่พบ"}\\n" +
                        "ตำแหน่งกลุ่ม: X ${motionX.toInt()}  Y ${motionY.toInt()}\\n" +
                        "ขนาดกลุ่มโดยประมาณ: ${motionRadius.toInt()} px\\n\\n" +
                        "ข้อมูลนี้เป็นผลทดลอง ยังไม่ใช้สั่งกดอัตโนมัติ"

                    else ->
                        "ภาพรวมการตรวจจับ\\n\\n" +
                        "🔵 วงกลมสีฟ้า: ${if (blueFound) "พบ" else "ไม่พบ"}  |  จุดในเขต: $blueCount | ทั้งจอ: $blueScreenCount\\n" +
                        "ตำแหน่ง: X ${blueX.toInt()}  Y ${blueY.toInt()}  |  รัศมี: ${blueRadius.toInt()} px\\n\\n" +
                        "🟡 วงกลมสีเหลือง: ${if (yellowFound) "พบ" else "ไม่พบ"}  |  จุดในเขต: $yellowCount | ทั้งจอ: $yellowScreenCount\\n" +
                        "ตำแหน่ง: X ${yellowX.toInt()}  Y ${yellowY.toInt()}  |  รัศมี: ${yellowRadius.toInt()} px\\n\\n" +
                        "การเคลื่อนไหวใกล้วงเหลือง: ${if (motionFound) "พบ" else "ยังไม่พบ"}\\n" +
                        "สถานะรอบ: $roundEventText\\n" +
                        "ตำแหน่งแตะควบคุม: ${if (autoTouchValid) "X ${autoTouchX.toInt()} Y ${autoTouchY.toInt()} (กลางวงขอบเขต)" else "ยังไม่มีวงขอบเขต"}\\n" +
                        "สถานะระบบกดอัตโนมัติ: ปิดอยู่\\n\\n" +
                        "เลือกหัวข้อด้านบนเพื่อดูข้อมูลละเอียด"
                }
            }

            if (::autoStatus.isInitialized) {
                updateAutoStatus()
            }

            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ปิดระบบกดอัตโนมัติไว้ชั่วคราวเพื่อความปลอดภัย
        prefs.edit()
            .putBoolean("auto_fishing_enabled", false)
            .apply()

        FishingAccessibilityService.instance?.releaseScreen()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "Slayer Auto Fishing"
            textSize = 24f
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
        }

        autoStatus = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }

        detectionStatus = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
            text = "กำลังรอข้อมูลตรวจจับ..."
        }

        // ปิดปุ่มเริ่มอัตโนมัติไว้ก่อน
        autoButton = Button(this).apply {
            text = "เริ่มระบบกดอัตโนมัติ"
            isEnabled = true
            setOnClickListener {
                if (prefs.getBoolean("auto_fishing_enabled", false)) {
                    stopAutomaticFishing()
                } else {
                    startAutomaticFishing()
                }
            }
        }

        val stopButton = Button(this).apply {
            text = "หยุดตกปลาอัตโนมัติ"
            setOnClickListener {
                stopAutomaticFishing()
            }
        }

        val learningStatus = TextView(this).apply {
            textSize = 14f
            setPadding(8, 8, 8, 8)
            text = "AI Learning: ยังไม่มีผลการตกปลา"
        }

        fun refreshLearningStatus() {
            val learned = AdaptiveFishingLearner.snapshot(this)
            val rate = if (learned.samples == 0) 0 else
                (learned.successes * 100 / learned.samples)
            learningStatus.text =
                "AI Learning | สำเร็จ ${learned.successes} | พลาด ${learned.misses} | อัตราสำเร็จ ${rate}%\\n" +
                "จังหวะกด ${"%.1f".format(learned.holdGap)} px | จังหวะปล่อย ${"%.1f".format(learned.releaseGap)} px"
        }

        val learningButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val successButton = Button(this).apply {
            text = "ตกได้ ✓"
            setOnClickListener {
                val learned = AdaptiveFishingLearner.recordOutcome(
                    this@MainActivity,
                    true,
                    prefs.getFloat("ai_current_gap", 0f),
                    prefs.getInt("ai_current_confidence", 0)
                )
                refreshLearningStatus()
                autoStatus.text = "บันทึกผลสำเร็จแล้ว AI ปรับจังหวะใหม่"
            }
        }

        val missButton = Button(this).apply {
            text = "พลาด ✕"
            setOnClickListener {
                AdaptiveFishingLearner.recordOutcome(
                    this@MainActivity,
                    false,
                    prefs.getFloat("ai_current_gap", 0f),
                    prefs.getInt("ai_current_confidence", 0)
                )
                refreshLearningStatus()
                autoStatus.text = "บันทึกผลพลาดแล้ว AI จะปล่อยเร็วขึ้น"
            }
        }

        learningButtons.addView(successButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        learningButtons.addView(missButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // ปุ่มทดสอบระบบโดยไม่เข้าเกม
        val testReport = TextView(this).apply {
            textSize = 15f
            setPadding(8, 16, 8, 16)
            text = "ยังไม่ได้ทดสอบระบบ"
        }

        val selfTestButton = Button(this).apply {
            text = "ทดสอบระบบโดยไม่เข้าเกม"
            setOnClickListener {
                stopAutomaticFishing()
                testReport.text = SelfTest.runAll()
            }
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

        val panelButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun addPanelButton(label: String, panel: String) {
            val button = Button(this).apply {
                text = label
                textSize = 12f
                setOnClickListener {
                    selectedPanel = panel
                    handler.removeCallbacks(refreshResults)
                    handler.post(refreshResults)
                }
            }
            panelButtons.addView(
                button,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
        }

        addPanelButton("ภาพรวม", "overview")
        addPanelButton("วงแหวน", "ring")
        addPanelButton("เคลื่อนไหว", "motion")

        layout.addView(title)
        layout.addView(status)
        layout.addView(autoStatus)
        layout.addView(autoButton)
        layout.addView(stopButton)
        layout.addView(learningStatus)
        layout.addView(learningButtons)
        layout.addView(selfTestButton)
        layout.addView(testReport)
        layout.addView(panelButtons)
        layout.addView(detectionStatus)
        layout.addView(accessibilityButton)
        layout.addView(captureButton)

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(layout)
        }

        setContentView(scrollView)

        updateStatus()
        updateAutoStatus()
        refreshLearningStatus()
    }

    private fun isAccessibilityEnabled(): Boolean {
        val component = ComponentName(
            this,
            FishingAccessibilityService::class.java
        )

        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()

        return enabledServices.split(':').any {
            it.equals(
                component.flattenToString(),
                ignoreCase = true
            )
        }
    }

    private fun updateAutoStatus() {
        if (!::autoStatus.isInitialized) return

        val enabled = prefs.getBoolean("auto_fishing_enabled", false)
        autoStatus.text = if (enabled) {
            "สถานะตกปลาอัตโนมัติ: เปิดอยู่ (หยุดได้ทุกเมื่อ)"
        } else {
            "สถานะตกปลาอัตโนมัติ: ปิดอยู่"
        }

        if (::autoButton.isInitialized) {
            autoButton.text = if (enabled) {
                "หยุดระบบกดอัตโนมัติ"
            } else {
                "เริ่มระบบกดอัตโนมัติ"
            }
            autoButton.isEnabled = true
        }
    }

    private fun startAutomaticFishing() {
        if (!isAccessibilityEnabled() ||
            FishingAccessibilityService.instance == null
        ) {
            autoStatus.text = "ยังเริ่มไม่ได้: กรุณาเปิดสิทธิ์การช่วยเหลือพิเศษก่อน"
            return
        }

        if (!prefs.getBoolean("ring_enabled", false)) {
            autoStatus.text = "ยังเริ่มไม่ได้: กรุณาตั้งค่าวงขอบเขตให้เรียบร้อยก่อน"
            return
        }

        // ต้องมีเฟรมภาพจริงจากบริการจับภาพล่าสุดก่อนเปิดระบบกด
        val lastFrameTime = prefs.getLong("last_analysis_time", 0L)
        val frameAge = if (lastFrameTime > 0L) {
            SystemClock.elapsedRealtime() - lastFrameTime
        } else {
            Long.MAX_VALUE
        }
        if (frameAge < 0L || frameAge > 2000L) {
            autoStatus.text =
                "ยังเริ่มไม่ได้: ไม่พบภาพหน้าจอล่าสุด กรุณาอนุญาตจับภาพและรอให้ระบบอ่านภาพก่อน"
            return
        }

        prefs.edit()
            .putBoolean("auto_fishing_enabled", true)
            .apply()
        updateAutoStatus()
    }

    private fun stopAutomaticFishing() {
        prefs.edit()
            .putBoolean("auto_fishing_enabled", false)
            .apply()

        FishingAccessibilityService.instance?.releaseScreen()
        updateAutoStatus()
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
            updateAutoStatus()
            handler.removeCallbacks(refreshResults)
            handler.post(refreshResults)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refreshResults)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshResults)
        super.onDestroy()
    }

    private fun updateStatus() {
        status.text = if (isAccessibilityEnabled()) {
            "สถานะ: เปิดสิทธิ์การช่วยเหลือพิเศษแล้ว"
        } else {
            "สถานะ: ยังไม่ได้เปิดสิทธิ์การช่วยเหลือพิเศษ"
        }
    }
}
