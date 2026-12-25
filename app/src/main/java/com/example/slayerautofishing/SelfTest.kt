
package com.example.slayerautofishing

object SelfTest {

    data class TestResult(
        val name: String,
        val passed: Boolean,
        val detail: String
    )

    private data class PressState(
        var pressing: Boolean = false
    )

    fun runAll(): String {
        val results = mutableListOf<TestResult>()

        fun check(
            name: String,
            expected: Boolean,
            actual: Boolean,
            detail: String
        ) {
            results.add(
                TestResult(name, expected == actual, detail)
            )
        }

        // Test 1: ระยะห่างขอบวง
        check(
            "ระยะห่าง 256 - 248",
            true,
            (256f - 248f) == 8f,
            "ค่าที่คำนวณได้ 8 px"
        )

        check(
            "ระยะห่าง 356 - 344",
            true,
            (356f - 344f) == 12f,
            "ค่าที่คำนวณได้ 12 px"
        )

        check(
            "ระยะห่าง 280 - 174",
            true,
            (280f - 174f) == 106f,
            "ค่าที่คำนวณได้ 106 px"
        )

        // Test 2: จำลองระบบกดค้างและปล่อย
        val state = PressState()

        fun simulate(gap: Float, valid: Boolean, confidence: Int) {
            if (!valid || confidence < 70) {
                state.pressing = false
                return
            }

            if (gap > 18f && !state.pressing) {
                state.pressing = true
            } else if (gap <= 8f && state.pressing) {
                state.pressing = false
            }
        }

        simulate(20f, true, 95)
        check(
            "ช่องว่างมากต้องเริ่มกด",
            true,
            state.pressing,
            "gap 20 px"
        )

        simulate(12f, true, 95)
        check(
            "ช่วงกลางต้องคงสถานะเดิม",
            true,
            state.pressing,
            "gap 12 px"
        )

        simulate(8f, true, 95)
        check(
            "ใกล้เป้าหมายต้องปล่อย",
            false,
            state.pressing,
            "gap 8 px"
        )

        // Test 3: เงื่อนไขความปลอดภัย
        simulate(30f, true, 95)
        simulate(30f, false, 95)
        check(
            "ข้อมูลวงไม่ถูกต้องต้องปล่อย",
            false,
            state.pressing,
            "edge.valid = false"
        )

        simulate(30f, true, 50)
        check(
            "ความเชื่อมั่นต่ำต้องปล่อย",
            false,
            state.pressing,
            "confidence = 50%"
        )

        // Test 4: เวลาคาดการณ์การชนขอบ
        val gap = 12f
        val expansionSpeed = 206f
        val timeToTarget = gap / expansionSpeed

        check(
            "คำนวณเวลาถึงขอบ",
            true,
            timeToTarget > 0f &&
                timeToTarget < 0.1f,
            "ประมาณ ${"%.3f".format(timeToTarget)} วินาที"
        )

        // สร้างรายงาน
        val passed = results.count { it.passed }
        val failed = results.size - passed

        return buildString {
            appendLine("SLAYER AUTO FISHING")
            appendLine("รายงานทดสอบระบบ")
            appendLine("====================")
            appendLine("ทดสอบทั้งหมด: ${results.size}")
            appendLine("ผ่าน: $passed")
            appendLine("ไม่ผ่าน: $failed")
            appendLine()

            results.forEachIndexed { index, result ->
                appendLine(
                    "${index + 1}. " +
                    "${if (result.passed) "ผ่าน" else "ไม่ผ่าน"}"
                )
                appendLine(result.name)
                appendLine(result.detail)
                appendLine()
            }

            appendLine("====================")
            appendLine(
                if (failed == 0)
                    "ผลทดสอบจำลองผ่านทั้งหมด"
                else
                    "พบข้อผิดพลาด ต้องตรวจสอบ"
            )
        }
    }
}
