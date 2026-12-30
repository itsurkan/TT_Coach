package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.headSkeleton
import com.ttcoachai.shared.models.Handedness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class CameraViewMonitorTest {

    private var nowMs = 0L
    private val monitor = CameraViewMonitor(aspectRatio = 1f, handedness = Handedness.RIGHT)

    /** Feeds [angle] every 100 ms for [durationMs]. */
    private fun feed(angle: Float, durationMs: Long): CameraView? {
        var view: CameraView? = monitor.view
        repeat((durationMs / 100L).toInt()) {
            view = monitor.onFrame(headSkeleton(angle), nowMs)
            nowMs += 100L
        }
        return view
    }

    @Test fun readyNeedsEnoughSamplesOverEnoughTime() {
        assertNull(feed(0f, 1500L)) // 15 samples but only 1400 ms
        assertNull(monitor.angleDeg)
        assertEquals(CameraView.SIDE, feed(0f, 100L))
        assertEquals(0f, monitor.angleDeg!!, 0.5f)
    }

    @Test fun readyNeedsEightSamples() {
        repeat(7) { monitor.onFrame(headSkeleton(0f), it * 300L) } // 7 samples over 1800 ms
        assertNull(monitor.view)
        assertEquals(CameraView.SIDE, monitor.onFrame(headSkeleton(0f), 2100L))
    }

    @Test fun eachSideIsNamed() {
        for ((angle, view) in listOf(
            0f to CameraView.SIDE, 36f to CameraView.FRONT_45,
            68f to CameraView.FRONT, -60f to CameraView.BEHIND
        )) {
            monitor.reset()
            assertEquals(view, feed(angle, 2000L), "angle $angle")
        }
    }

    @Test fun beforeConfirmationTheViewFollowsAtOnce() {
        feed(0f, 2000L)
        assertEquals(CameraView.FRONT_45, feed(36f, 3000L))
    }

    @Test fun smallExcursionOverTheBoundaryDoesNotSwitch() {
        feed(0f, 2000L)
        assertEquals(CameraView.SIDE, feed(11f, 6000L)) // 10 + 2 deg slack
    }

    private fun confirm(angle: Float = 0f) {
        feed(angle, 2000L)
        monitor.onStroke(angle)
        monitor.onStroke(angle)
        assertTrue(monitor.isConfirmed)
    }

    @Test fun twoFittingStrokesInARowConfirmTheView() {
        feed(0f, 2000L)
        monitor.onStroke(0f)
        monitor.onStroke(68f)
        monitor.onStroke(0f)
        assertFalse(monitor.isConfirmed)
        monitor.onStroke(null) // changes nothing
        monitor.onStroke(0f)
        assertTrue(monitor.isConfirmed)
    }

    @Test fun timeAloneNeverChangesAConfirmedView() {
        confirm()
        assertEquals(CameraView.SIDE, feed(68f, 20_000L))
    }

    @Test fun lostPlayerRestartsTheCandidateClock() {
        confirm()
        feed(68f, 4000L)
        nowMs += 5000L // player left the frame
        assertEquals(CameraView.SIDE, monitor.onFrame(emptyList(), nowMs))
        assertNull(monitor.angleDeg)
        feed(68f, 4000L)
        monitor.onStroke(68f)
        assertEquals(CameraView.SIDE, monitor.onStroke(68f))
        feed(68f, 2000L)
        assertEquals(CameraView.FRONT, monitor.onStroke(68f))
        assertTrue(monitor.isConfirmed)
    }

    @Test fun resetForgetsTheViewAndTheConfirmation() {
        confirm()
        monitor.reset()
        assertNull(monitor.view)
        assertFalse(monitor.isConfirmed)
    }

    @Test fun confirmedBehindFollowsTheWindowAtOnce() {
        confirm(-60f)
        assertEquals(CameraView.SIDE, feed(0f, 3500L))
        assertFalse(monitor.isConfirmed)
        assertEquals(CameraView.SIDE, monitor.onStroke(0f))
    }

    @Test fun confirmedViewWithoutCuesFollowsTheWindowAtOnce() {
        val noFront = CameraViewMonitor(1f, Handedness.RIGHT) { it != CameraView.FRONT }
        var t = 0L
        fun feedNoFront(angle: Float) = repeat(35) {
            noFront.onFrame(headSkeleton(angle), t)
            t += 100L
        }
        feedNoFront(68f)
        noFront.onStroke(68f)
        noFront.onStroke(68f)
        assertTrue(noFront.isConfirmed)
        feedNoFront(0f)
        assertEquals(CameraView.SIDE, noFront.view)
        assertFalse(noFront.isConfirmed)
        assertEquals(CameraView.SIDE, noFront.onStroke(0f))
    }
}
