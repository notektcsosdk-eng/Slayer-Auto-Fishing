
package com.example.slayerautofishing

import android.content.Context
import android.os.SystemClock
import java.util.Locale

object DiagnosticRecorder {

    private const val DURATION = 60_000L
    private const val INTERVAL = 250L

    fun start(context: Context) {
        val prefs = context.getSharedPreferences(
            "fishing_detection",
            Context.MODE_PRIVATE
        )

        prefs.edit()
            .putBoolean("auto_fishing_enabled", false)
            .putBoolean("report_active", true)
            .putBoolean("report_complete", false)
            .putLong("report_started", SystemClock.elapsedRealtime())
            .putLong("report_last_sample", 0L)
            .putString("report_data", "")
            .apply()

        FishingAccessibilityService.instance?.releaseScreen()
    }

    fun record(
        context: Context,
        blueFound: Boolean,
        yellowFound: Boolean,
        blueCount: Int,
        yellowCount: Int,
        blueX: Float,
        blueY: Float,
        blueRadius: Float,
        yellowX: Float,
        yellowY: Float,
        yellowRadius: Float,
        blueSpeed: Float,
        yellowSpeed: Float,
        yellowRadiusSpeed: Float,
        blueInner: Float,
        yellowOuter: Float,
        gap: Float,
        confidence: Int,
        valid: Boolean
    ) {
        val prefs = context.getSharedPreferences(
            "fishing_detection",
            Context.MODE_PRIVATE
        )

        if (!prefs.getBoolean("report_active", false)) return

        val now = SystemClock.elapsedRealtime()
        val started = prefs.getLong("report_started", now)

        if (now - started >= DURATION) {
            prefs.edit()
                .putBoolean("report_active", false)
                .putBoolean("report_complete", true)
                .apply()
            return
        }

        val last = prefs.getLong("report_last_sample", 0L)
        if (now - last < INTERVAL) return

        fun number(value: Float): String =
            String.format(Locale.US, "%.1f", value)

        val line = listOf(
            (now - started).toString(),
            blueFound.toString(),
            yellowFound.toString(),
            blueCount.toString(),
            yellowCount.toString(),
            number(blueX),
            number(blueY),
            number(blueRadius),
            number(yellowX),
            number(yellowY),
            number(yellowRadius),
            number(blueSpeed),
            number(yellowSpeed),
            number(yellowRadiusSpeed),
            number(blueInner),
            number(yellowOuter),
            number(gap),
            confidence.toString(),
            valid.toString()
        ).joinToString(",")

        val oldData = prefs.getString("report_data", "").orEmpty()
        val newData = if (oldData.isBlank()) {
            line
        } else {
            "$oldData\n$line"
        }

        prefs.edit()
            .putString("report_data", newData)
            .putLong("report_last_sample", now)
            .apply()
    }

    fun getReport(context: Context): String {
        val prefs = context.getSharedPreferences(
            "fishing_detection",
            Context.MODE_PRIVATE
        )

        val data = prefs.getString("report_data", "").orEmpty()
        val rows = data.lines().filter { it.isNotBlank() }

        if (rows.isEmpty()) {
            return "ยังไม่มีข้อมูลรายงาน กรุณาเริ่มเก็บข้อมูลก่อน"
        }

        val complete = prefs.getBoolean("report_complete", false)

        return buildString {
            appendLine("SLAYER AUTO FISHING")
            appendLine("รายงานตรวจจับวงแหวน")
            appendLine(
                if (complete) "สถานะ: เก็บข้อมูลครบ 60 วินาที"
                else "สถานะ: ยังเก็บข้อมูลไม่ครบ"
            )
            appendLine("จำนวนตัวอย่าง: ${rows.size}")
            appendLine()
            appendLine(
                "เวลาหลังเริ่มเก็บ(ms),ฟ้าพบ,เหลืองพบ,จำนวนจุดฟ้า,จำนวนจุดเหลือง,ฟ้าX,ฟ้าY,รัศมีฟ้า,เหลืองX,เหลืองY,รัศมีเหลือง,ความเร็วฟ้า,ความเร็วเหลือง,ความเร็วขยาย,ขอบในฟ้า,ขอบนอกเหลือง,ช่องว่าง,ความเชื่อมั่น,วัดได้"
            )

            rows.forEach { appendLine(it) }

            appendLine()
            appendLine("จบรายงาน")
        }
    }
}
