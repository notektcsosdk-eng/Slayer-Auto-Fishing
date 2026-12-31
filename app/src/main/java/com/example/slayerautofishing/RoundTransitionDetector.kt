package com.example.slayerautofishing

/**
 * Detects a possible round transition without claiming that a catch succeeded.
 * A transition is emitted only after both markers were stable and then absent
 * continuously for the configured duration while the detection ring is enabled.
 */
class RoundTransitionDetector(
    private val stableFramesRequired: Int = 3,
    private val missingDurationMs: Long = 600L
) {
    enum class Event {
        WAITING,
        TRACKING,
        TRANSITION_CANDIDATE
    }

    private var stableFrames = 0
    private var missingSinceMs = 0L
    private var trackingEstablished = false
    private var candidateLatched = false

    fun update(
        enabled: Boolean,
        blueFound: Boolean,
        yellowFound: Boolean,
        nowMs: Long
    ): Event {
        if (!enabled) {
            reset()
            return Event.WAITING
        }

        if (blueFound && yellowFound) {
            stableFrames++
            missingSinceMs = 0L
            if (stableFrames >= stableFramesRequired) {
                trackingEstablished = true
                candidateLatched = false
            }
            return if (trackingEstablished) Event.TRACKING else Event.WAITING
        }

        stableFrames = 0
        if (!trackingEstablished) return Event.WAITING
        if (candidateLatched) return Event.TRANSITION_CANDIDATE

        if (missingSinceMs == 0L) missingSinceMs = nowMs
        if (nowMs - missingSinceMs >= missingDurationMs) {
            candidateLatched = true
            return Event.TRANSITION_CANDIDATE
        }
        return Event.TRACKING
    }

    fun reset() {
        stableFrames = 0
        missingSinceMs = 0L
        trackingEstablished = false
        candidateLatched = false
    }
}
