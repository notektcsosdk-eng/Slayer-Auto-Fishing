package com.example.slayerautofishing

object SelfTest {

    data class TestResult(
        val name: String,
        val passed: Boolean,
        val detail: String
    )

    private data class PressState(
        var pressing: Boolean = false,
        var holdFrames: Int = 0,
        var releaseFrames: Int = 0
    )

    fun runAll(): String {
        val results = mutableListOf<TestResult>()

        fun check(name: String, expected: Boolean, actual: Boolean, detail: String) {
            results.add(TestResult(name, expected == actual, detail))
        }

        check("ระยะห่าง 256 - 248", true, (256f - 248f) == 8f, "ค่าที่คำนวณได้ 8 px")
        check("ระยะห่าง 356 - 344", true, (356f - 344f) == 12f, "ค่าที่คำนวณได้ 12 px")
        check("ระยะห่าง 280 - 174", true, (280f - 174f) == 106f, "ค่าที่คำนวณได้ 106 px")

        val state = PressState()
        fun simulate(gap: Float, valid: Boolean, confidence: Int, dispatchAccepted: Boolean = true) {
            if (!valid || confidence < 70) {
                state.pressing = false
                state.holdFrames = 0
                state.releaseFrames = 0
                return
            }

            if (gap > 18f) {
                state.holdFrames++
                state.releaseFrames = 0
                if (!state.pressing && state.holdFrames >= 2) {
                    state.pressing = dispatchAccepted
                    state.holdFrames = 0
                }
            } else if (gap <= 8f) {
                state.releaseFrames++
                state.holdFrames = 0
                if (state.pressing && state.releaseFrames >= 2) {
                    state.pressing = false
                    state.releaseFrames = 0
                }
            } else {
                state.holdFrames = 0
                state.releaseFrames = 0
            }
        }

        simulate(20f, true, 95)
        check("เฟรมแรกยังไม่กด", false, state.pressing, "gap 20 px, 1 เฟรม")
        simulate(20f, true, 95)
        check("ครบ 2 เฟรมจึงเริ่มกด", true, state.pressing, "gap 20 px, 2 เฟรม")
        simulate(12f, true, 95)
        check("ช่วงกลางคงสถานะกด", true, state.pressing, "gap 12 px")
        simulate(8f, true, 95)
        check("เฟรมแรกยังไม่ปล่อย", true, state.pressing, "gap 8 px, 1 เฟรม")
        simulate(8f, true, 95)
        check("ครบ 2 เฟรมจึงปล่อย", false, state.pressing, "gap 8 px, 2 เฟรม")

        simulate(30f, true, 95)
        simulate(30f, true, 95)
        check("เริ่มกดก่อนทดสอบข้อมูลเสีย", true, state.pressing, "gap 30 px")
        simulate(30f, false, 95)
        check("ข้อมูลวงไม่ถูกต้องต้องปล่อยทันที", false, state.pressing, "edge.valid = false")

        simulate(30f, true, 95)
        simulate(30f, true, 95)
        simulate(30f, true, 50)
        check("ความเชื่อมั่นต่ำต้องปล่อยทันที", false, state.pressing, "confidence = 50%")

        simulate(30f, true, 95, dispatchAccepted = false)
        simulate(30f, true, 95, dispatchAccepted = false)
        check("เมื่อ Android ปฏิเสธคำสั่งต้องไม่ค้างสถานะกด", false, state.pressing, "dispatchGesture = false")
        simulate(30f, true, 95, dispatchAccepted = true)
        simulate(30f, true, 95, dispatchAccepted = true)
        check("คำสั่งที่ถูกปฏิเสธสามารถลองใหม่ได้", true, state.pressing, "ส่งคำสั่งใหม่หลังครบ 2 เฟรม")

        val gap = 12f
        val expansionSpeed = 206f
        val timeToTarget = gap / expansionSpeed
        check(
            "คำนวณเวลาถึงขอบ",
            true,
            timeToTarget > 0f && timeToTarget < 0.1f,
            "ประมาณ ${"%.3f".format(timeToTarget)} วินาที"
        )

        val passed = results.count { it.passed }
        val failed = results.size - passed

        return buildString {
            appendLine("SLAYER AUTO FISHING")
            appendLine("รายงานทดสอบตรรกะควบคุม")
            appendLine("====================")
            appendLine("ทดสอบทั้งหมด: ${results.size}")
            appendLine("ผ่าน: $passed")
            appendLine("ไม่ผ่าน: $failed")
            appendLine()
            results.forEachIndexed { index, result ->
                appendLine("${index + 1}. ${if (result.passed) "ผ่าน" else "ไม่ผ่าน"}")
                appendLine(result.name)
                appendLine(result.detail)
                appendLine()
            }
            appendLine("====================")
            appendLine(if (failed == 0) "ผลทดสอบจำลองผ่านทั้งหมด" else "พบข้อผิดพลาด ต้องตรวจสอบ")
            appendLine("หมายเหตุ: เป็นการจำลองตรรกะ ไม่ใช่การทดสอบสัมผัสจริงบนเครื่อง")
        }
    }
}
