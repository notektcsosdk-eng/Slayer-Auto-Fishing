
package com.example.slayerautofishing

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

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
            setPadding(0, 32, 0, 32)
        }

        val button = Button(this).apply {
            text = "เปิดการช่วยเหลือพิเศษ"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(button)
        setContentView(layout)

        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            updateStatus()
        }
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
            it.equals(component.flattenToString(), ignoreCase = true)
        }

        status.text = if (enabled) {
            "สถานะ: เปิดสิทธิ์การช่วยเหลือพิเศษแล้ว"
        } else {
            "สถานะ: ยังไม่ได้เปิดสิทธิ์การช่วยเหลือพิเศษ"
        }
    }
}
