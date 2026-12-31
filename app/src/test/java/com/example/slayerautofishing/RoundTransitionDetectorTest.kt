package com.example.slayerautofishing

import org.junit.Assert.assertEquals
import org.junit.Test

class RoundTransitionDetectorTest {
    @Test
    fun doesNotReportMissingMarkersBeforeStableTracking() {
        val detector = RoundTransitionDetector()
        repeat(10) { detector.update(true, false, false, it * 100L) }
        assertEquals(
            RoundTransitionDetector.Event.WAITING,
            detector.update(true, false, false, 1_000L)
        )
    }

    @Test
    fun reportsCandidateOnlyAfterContinuousAbsence() {
        val detector = RoundTransitionDetector(missingDurationMs = 600L)
        repeat(3) { detector.update(true, true, true, it * 100L) }
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, false, false, 400L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, false, false, 900L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRANSITION_CANDIDATE,
            detector.update(true, false, false, 1_000L)
        )
    }

    @Test
    fun reappearanceClearsCandidateAndResumesTracking() {
        val detector = RoundTransitionDetector(missingDurationMs = 200L)
        repeat(3) { detector.update(true, true, true, it * 100L) }
        detector.update(true, false, false, 400L)
        assertEquals(
            RoundTransitionDetector.Event.TRANSITION_CANDIDATE,
            detector.update(true, false, false, 600L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, true, true, 700L)
        )
    }

    @Test
    fun disablingRingResetsDetector() {
        val detector = RoundTransitionDetector()
        repeat(3) { detector.update(true, true, true, it * 100L) }
        assertEquals(
            RoundTransitionDetector.Event.WAITING,
            detector.update(false, false, false, 400L)
        )
        assertEquals(
            RoundTransitionDetector.Event.WAITING,
            detector.update(true, false, false, 500L)
        )
    }
}

    @Test
    fun oneMissingMarkerStartsTransitionTimer() {
        val detector = RoundTransitionDetector(missingDurationMs = 300L)
        repeat(3) { detector.update(true, true, true, it * 100L) }

        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, true, false, 400L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRANSITION_CANDIDATE,
            detector.update(true, true, false, 700L)
        )
    }

    @Test
    fun briefMarkerReappearanceRestartsMissingTimer() {
        val detector = RoundTransitionDetector(missingDurationMs = 300L)
        repeat(3) { detector.update(true, true, true, it * 100L) }

        detector.update(true, false, false, 400L)
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, false, false, 600L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, true, true, 650L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRACKING,
            detector.update(true, false, false, 700L)
        )
        assertEquals(
            RoundTransitionDetector.Event.TRANSITION_CANDIDATE,
            detector.update(true, false, false, 1_000L)
        )
    }
