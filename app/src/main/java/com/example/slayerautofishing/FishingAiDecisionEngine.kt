package com.example.slayerautofishing

import kotlin.math.abs

/**
 * On-device decision layer for the fishing mini-game.
 *
 * This is a predictive, deterministic AI foundation: it learns a smoothed
 * gap velocity from recent frames and predicts the gap shortly ahead.
 * It deliberately fails safe when observations are invalid or confidence is low.
 */
internal class FishingAiDecisionEngine(
    private val holdGap: Float = 18f,
    private val releaseGap: Float = 8f,
    private val minConfidence: Int = 70,
    private val predictionHorizonMs: Long = 180L,
    private val requiredFrames: Int = 2
) {
    enum class Action { NONE, HOLD, RELEASE }

    data class Decision(
        val action: Action,
        val predictedGap: Float,
        val gapVelocityPerSecond: Float,
        val timeToContactMs: Long?,
        val confidence: Int,
        val reason: String
    )

    private var activeHoldGap = holdGap
    private var activeReleaseGap = releaseGap

    fun updateThresholds(hold: Float, release: Float) {
        activeHoldGap = hold.coerceIn(10f, 80f)
        activeReleaseGap = release.coerceIn(2f, activeHoldGap - 2f)
    }

    private var previousGap: Float? = null
    private var previousTimeMs: Long = 0L
    private var smoothedVelocity = 0f
    private var holdFrames = 0
    private var releaseFrames = 0
    var isPressing: Boolean = false
        private set

    fun update(valid: Boolean, confidence: Int, gap: Float, nowMs: Long): Decision {
        if (!valid || confidence < minConfidence || !gap.isFinite()) {
            previousGap = null
            previousTimeMs = 0L
            smoothedVelocity = 0f
            holdFrames = 0
            releaseFrames = 0
            val action = forceRelease()
            return Decision(action, gap, 0f, null, confidence, "ข้อมูลไม่ชัดเจน: ปลอดภัยโดยปล่อย")
        }

        val oldGap = previousGap
        if (oldGap != null && previousTimeMs > 0L) {
            val dt = (nowMs - previousTimeMs).coerceIn(1L, 500L) / 1000f
            val measuredVelocity = ((gap - oldGap) / dt).coerceIn(-1200f, 1200f)
            smoothedVelocity = if (previousTimeMs == 0L) measuredVelocity
                else smoothedVelocity * 0.65f + measuredVelocity * 0.35f
        } else {
            smoothedVelocity = 0f
        }
        previousGap = gap
        previousTimeMs = nowMs

        val horizon = predictionHorizonMs / 1000f
        val predictedGap = gap + smoothedVelocity * horizon
        val timeToContact = if (smoothedVelocity < -1f && gap > 0f) {
            ((gap / -smoothedVelocity) * 1000f).toLong().coerceAtLeast(0L)
        } else null

        val action = when {
            predictedGap > activeHoldGap -> {
                holdFrames++
                releaseFrames = 0
                if (!isPressing && holdFrames >= requiredFrames) {
                    holdFrames = 0
                    Action.HOLD
                } else Action.NONE
            }
            predictedGap <= activeReleaseGap -> {
                releaseFrames++
                holdFrames = 0
                if (isPressing && releaseFrames >= requiredFrames) {
                    releaseFrames = 0
                    isPressing = false
                    Action.RELEASE
                } else Action.NONE
            }
            else -> {
                holdFrames = 0
                releaseFrames = 0
                Action.NONE
            }
        }

        val reason = when {
            action == Action.HOLD -> "AI คาดการณ์ว่ายังมีระยะ: เริ่มกดค้าง"
            action == Action.RELEASE -> "AI คาดการณ์ว่าใกล้ถึงจุดเป้าหมาย: ปล่อย"
            predictedGap > holdGap -> "ติดตามเป้าหมายและรอจังหวะกด"
            predictedGap <= releaseGap -> "ติดตามจังหวะปล่อย"
            else -> "ปรับการคาดการณ์จากการเคลื่อนไหว"
        }
        return Decision(action, predictedGap, smoothedVelocity, timeToContact, confidence, reason)
    }

    fun onHoldResult(accepted: Boolean) {
        isPressing = accepted
        holdFrames = 0
    }

    fun onGestureLost() {
        isPressing = false
        holdFrames = 0
        releaseFrames = 0
    }

    fun forceRelease(): Action {
        holdFrames = 0
        releaseFrames = 0
        if (!isPressing) return Action.NONE
        isPressing = false
        return Action.RELEASE
    }
}
