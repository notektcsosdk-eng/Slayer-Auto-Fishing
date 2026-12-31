package com.example.slayerautofishing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FishingAiDecisionEngineTest {

    @Test
    fun holdsAfterTwoConfidentFramesWhenPredictedGapIsLarge() {
        val ai = FishingAiDecisionEngine()
        assertEquals(
            FishingAiDecisionEngine.Action.NONE,
            ai.update(true, 95, 40f, 1_000L).action
        )
        val decision = ai.update(true, 95, 39f, 1_100L)
        assertEquals(FishingAiDecisionEngine.Action.HOLD, decision.action)
        assertTrue(decision.predictedGap > 18f)
    }

    @Test
    fun releasesWhenPredictionShowsTargetIsNear() {
        val ai = FishingAiDecisionEngine()
        ai.update(true, 95, 40f, 1_000L)
        val hold = ai.update(true, 95, 39f, 1_100L)
        assertEquals(FishingAiDecisionEngine.Action.HOLD, hold.action)
        ai.onHoldResult(true)

        var release: FishingAiDecisionEngine.Decision? = null
        for (frame in 0 until 12) {
            val result = ai.update(true, 95, 2f, 1_200L + frame * 100L)
            if (result.action == FishingAiDecisionEngine.Action.RELEASE) {
                release = result
                break
            }
        }
        assertEquals(FishingAiDecisionEngine.Action.RELEASE, release?.action)
        assertTrue((release?.predictedGap ?: 99f) <= 8f)
        assertFalse(ai.isPressing)
    }

    @Test
    fun invalidOrLowConfidenceObservationFailsSafe() {
        val ai = FishingAiDecisionEngine()
        ai.update(true, 95, 40f, 1_000L)
        assertEquals(FishingAiDecisionEngine.Action.HOLD, ai.update(true, 95, 40f, 1_100L).action)
        ai.onHoldResult(true)

        val decision = ai.update(false, 0, 0f, 1_200L)
        assertEquals(FishingAiDecisionEngine.Action.RELEASE, decision.action)
        assertFalse(ai.isPressing)
    }
}
