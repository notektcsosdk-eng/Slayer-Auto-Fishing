private fun measureRingEdges(
    blueMask: BooleanArray,
    yellowMask: BooleanArray,
    width: Int,
    height: Int,
    step: Int,
    blue: CircleResult,
    yellow: CircleResult
): RingEdgeResult {

    if (!yellow.found) {
        return RingEdgeResult(0f, 0f, 0f, 0, false)
    }

    // ใช้จุดกึ่งกลางของวงเหลืองเป็นจุดอ้างอิง
    val centerX = yellow.centerX
    val centerY = yellow.centerY

    val blueInnerValues = mutableListOf<Float>()
    val yellowOuterValues = mutableListOf<Float>()

    val screenWidth = width * step
    val screenHeight = height * step
    val maxRadius = minOf(screenWidth, screenHeight) / 2f

    // ตรวจทุก 2 องศา
    for (angle in 0 until 360 step 2) {

        val radians = Math.toRadians(angle.toDouble())
        val dx = kotlin.math.cos(radians).toFloat()
        val dy = kotlin.math.sin(radians).toFloat()

        val blueSegments = mutableListOf<Pair<Float, Float>>()

        var yellowStart = -1f
        var yellowEnd = -1f
        var yellowLength = 0
        var inYellow = false

        var blueStart = -1f
        var blueLength = 0
        var inBlue = false

        var radius = 8f

        while (radius <= maxRadius) {

            val px = centerX + dx * radius
            val py = centerY + dy * radius

            val gx = (px / step).toInt()
            val gy = (py / step).toInt()

            if (gx !in 0 until width ||
                gy !in 0 until height
            ) {
                radius += step.toFloat()
                continue
            }

            val index = gy * width + gx

            val isYellow = yellowMask[index]
            val isBlue = blueMask[index]

            if (isYellow) {
                if (!inYellow) {
                    yellowStart = radius
                    yellowLength = 0
                }

                yellowLength++
                yellowEnd = radius
                inYellow = true

            } else if (inYellow) {
                inYellow = false
            }

            if (isBlue && radius > 35f) {

                if (!inBlue) {
                    blueStart = radius
                    blueLength = 0
                }

                blueLength++
                inBlue = true

            } else if (inBlue) {

                if (blueLength >= 2) {
                    blueSegments.add(
                        Pair(blueStart, radius - step)
                    )
                }

                inBlue = false
                blueLength = 0
            }

            radius += step.toFloat()
        }

        if (inYellow && yellowLength >= 2) {
            // เก็บขอบนอกของวงเหลือง
            yellowOuterValues.add(yellowEnd)
        }

        if (inBlue && blueLength >= 2) {
            blueSegments.add(
                Pair(blueStart, radius - step)
            )
        }

        // เลือกแถบสีฟ้าที่ใกล้ขอบเหลืองที่สุด
        if (yellowEnd > 0f && blueSegments.isNotEmpty()) {

            val nearestBlue = blueSegments.minByOrNull {
                kotlin.math.abs(it.first - yellowEnd)
            }

            if (nearestBlue != null) {
                blueInnerValues.add(nearestBlue.first)
            }
        }
    }

    fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f

        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    val blueInner = median(blueInnerValues)
    val yellowOuter = median(yellowOuterValues)

    val matched = minOf(
        blueInnerValues.size,
        yellowOuterValues.size
    )

    val confidence = (matched * 100 / 180)
        .coerceIn(0, 100)

    val valid =
        matched >= 30 &&
        blueInner > 0f &&
        yellowOuter > 0f

    // ค่าบวก = เหลืองยังไม่ถึงขอบฟ้า
    // ค่าลบ = เหลืองขยายเลยขอบฟ้าแล้ว
    val gap = if (valid) {
        blueInner - yellowOuter
    } else {
        0f
    }

    return RingEdgeResult(
        blueInnerRadius = blueInner,
        yellowOuterRadius = yellowOuter,
        gap = gap,
        confidence = if (valid) confidence else 0,
        valid = valid
    )
}
