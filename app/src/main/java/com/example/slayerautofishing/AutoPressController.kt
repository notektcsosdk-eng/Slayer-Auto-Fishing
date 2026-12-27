package com.example.slayerautofishing

/**
 * Pure state machine for press/release decisions.
 * Android gesture dispatch remains in ScreenCaptureService.
 */
internal class AutoPressController {
    enum class Action { NONE, HOLD, RELEASE }

    private var holdFrames = 0
    private var releaseFrames = 0
    var isPressing: Boolean = false
        private set

    fun update(valid: Boolean, confidence: Int, gap: Float): Action {
        if (!valid || confidence < MIN_CONFIDENCE) {
            holdFrames = 0
            releaseFrames = 0
            return forceRelease()
        }
        return when {
            gap > HOLD_GAP -> {
                holdFrames++
                releaseFrames = 0
                if (!isPressing && holdFrames >= REQUIRED_FRAMES) {
                    holdFrames = 0
                    Action.HOLD
                } else Action.NONE
            }
            gap <= RELEASE_GAP -> {
                releaseFrames++
                holdFrames = 0
                if (isPressing && releaseFrames >= REQUIRED_FRAMES) {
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

    companion object {
        const val HOLD_GAP = 18f
        const val RELEASE_GAP = 8f
        const val MIN_CONFIDENCE = 70
        const val REQUIRED_FRAMES = 2
    }
}
