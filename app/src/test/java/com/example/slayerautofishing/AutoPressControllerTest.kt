package com.example.slayerautofishing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPressControllerTest {
    @Test fun holdsOnlyAfterTwoConsecutiveFrames() {
        val controller = AutoPressController()
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 90, 25f))
        assertEquals(AutoPressController.Action.HOLD, controller.update(true, 90, 25f))
        controller.onHoldResult(true)
        assertTrue(controller.isPressing)
    }

    @Test fun middleBandKeepsCurrentPressState() {
        val controller = AutoPressController()
        controller.update(true, 90, 25f)
        controller.update(true, 90, 25f)
        controller.onHoldResult(true)
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 90, 12f))
        assertTrue(controller.isPressing)
    }

    @Test fun releasesOnlyAfterTwoConsecutiveFramesAtThreshold() {
        val controller = AutoPressController()
        controller.update(true, 90, 25f)
        controller.update(true, 90, 25f)
        controller.onHoldResult(true)
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 90, 8f))
        assertEquals(AutoPressController.Action.RELEASE, controller.update(true, 90, 8f))
        assertFalse(controller.isPressing)
    }

    @Test fun invalidOrLowConfidenceDataReleasesImmediately() {
        val controller = AutoPressController()
        controller.update(true, 90, 25f)
        controller.update(true, 90, 25f)
        controller.onHoldResult(true)
        assertEquals(AutoPressController.Action.RELEASE, controller.update(false, 90, 25f))
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 69, 25f))
        assertFalse(controller.isPressing)
    }

    @Test fun rejectedGestureCanBeRetried() {
        val controller = AutoPressController()
        controller.update(true, 90, 25f)
        assertEquals(AutoPressController.Action.HOLD, controller.update(true, 90, 25f))
        controller.onHoldResult(false)
        assertFalse(controller.isPressing)
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 90, 25f))
        assertEquals(AutoPressController.Action.HOLD, controller.update(true, 90, 25f))
    }

    @Test fun cancelledGestureResetsState() {
        val controller = AutoPressController()
        controller.update(true, 90, 25f)
        controller.update(true, 90, 25f)
        controller.onHoldResult(true)
        controller.onGestureLost()
        assertFalse(controller.isPressing)
        assertEquals(AutoPressController.Action.NONE, controller.update(true, 90, 12f))
    }
}
