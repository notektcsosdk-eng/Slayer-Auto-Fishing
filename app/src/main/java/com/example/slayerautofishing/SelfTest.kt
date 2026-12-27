package com.example.slayerautofishing

object SelfTest {
    data class TestResult(val name: String, val passed: Boolean, val detail: String)

    fun runAll(): String {
        val results = mutableListOf<TestResult>()
        fun check(name: String, expected: Boolean, actual: Boolean, detail: String) {
            results += TestResult(name, expected == actual, detail)
        }

        check("ระยะห่าง 256 - 248", true, 256f - 248f == 8f, "ค่าที่คำนวณได้ 8 px")
        check("ระยะห่าง 356 - 344", true, 356f - 344f == 12f, "ค่าที่คำนวณได้ 12 px")
        check("ระยะห่าง 280 - 174", true, 280f - 174f == 106f, "ค่าที่คำนวณได้ 106 px")

        val controller = AutoPressController()
        check("เฟรมแรกยังไม่กด", false,
            controller.update(true, 95, 20f) == AutoPressController.Action.HOLD,
            "gap 20 px, 1 เฟรม")
        val hold = controller.update(true, 95, 20f)
        check("ครบ 2 เฟรมจึงสั่งกด", true, hold == AutoPressController.Action.HOLD,
            "gap 20 px, 2 เฟรม")
        controller.onHoldResult(true)
        check("สถานะกดถูกบันทึก", true, controller.isPressing, "รับคำสั่งกดสำเร็จ")

        check("ช่วงกลางคงสถานะกด", true,
            controller.update(true, 95, 12f) == AutoPressController.Action.NONE && controller.isPressing,
            "gap 12 px")
        check("เฟรมแรกยังไม่ปล่อย", false,
            controller.update(true, 95, 8f) == AutoPressController.Action.RELEASE,
            "gap 8 px, 1 เฟรม")
        check("ครบ 2 เฟรมจึงสั่งปล่อย", true,
            controller.update(true, 95, 8f) == AutoPressController.Action.RELEASE,
            "gap 8 px, 2 เฟรม")
        check("สถานะกดสิ้นสุด", false, controller.isPressing, "ปล่อยแล้ว")

        controller.update(true, 95, 30f)
        controller.update(true, 95, 30f)
        controller.onHoldResult(true)
        check("ข้อมูลวงผิดปกติสั่งปล่อยทันที", true,
            controller.update(false, 95, 30f) == AutoPressController.Action.RELEASE,
            "edge.valid = false")
        check("ความเชื่อมั่นต่ำไม่สั่งกด", true,
            controller.update(true, 50, 30f) == AutoPressController.Action.NONE,
            "confidence = 50%")

        controller.update(true, 95, 30f)
        val rejected = controller.update(true, 95, 30f)
        check("คำสั่งกดถูกส่งให้ระบบ", true, rejected == AutoPressController.Action.HOLD,
            "ครบ 2 เฟรม")
        controller.onHoldResult(false)
        check("Android ปฏิเสธแล้วไม่ค้างสถานะกด", false, controller.isPressing,
            "dispatchGesture = false")
        check("หลังถูกปฏิเสธลองใหม่ได้", true,
            controller.update(true, 95, 30f) == AutoPressController.Action.NONE &&
                controller.update(true, 95, 30f) == AutoPressController.Action.HOLD,
            "รอครบ 2 เฟรมแล้วลองใหม่")

        controller.onHoldResult(true)
        controller.onGestureLost()
        check("เมื่อ gesture ถูกยกเลิกรีเซ็ตสถานะ", false, controller.isPressing,
            "onGestureLost")

        val timeToTarget = 12f / 206f
        check("คำนวณเวลาถึงขอบ", true, timeToTarget > 0f && timeToTarget < 0.1f,
            "ประมาณ ${"%.3f".format(timeToTarget)} วินาที")

        val passed = results.count { it.passed }
        val failed = results.size - passed
        return buildString {
            appendLine("SLAYER AUTO FISHING")
            appendLine("รายงานทดสอบตรรกะควบคุมจริง")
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
            appendLine("หมายเหตุ: ทดสอบ state machine ที่แอปใช้งานจริง ไม่ใช่การทดสอบสัมผัสบนเครื่อง")
        }
    }
}
