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

        ai.update(true, 95, 35f, 1_200L)
        ai.update(true, 95, 25f, 1_300L)
        ai.update(true, 95, 15f, 1_400L)
        val release = ai.update(true, 95, 5f, 1_500L)
        assertEquals(FishingAiDecisionEngine.Action.RELEASE, release.action)
        assertTrue(release.predictedGap <= 8f)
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
