package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.headSkeleton
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CameraViewMonitorTest {

    private var nowMs = 0L
    private val monitor = CameraViewMonitor(aspectRatio = 1f)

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

    @Test fun beforeStickyTheViewFollowsAtOnce() {
        feed(0f, 2000L)
        assertEquals(CameraView.FRONT_45, feed(36f, 3000L))
    }

    @Test fun smallExcursionOverTheBoundaryDoesNotSwitch() {
        feed(0f, 2000L)
        assertEquals(CameraView.SIDE, feed(28f, 6000L)) // 25 + 4 deg slack
    }

    @Test fun stickyIgnoresAShortTurn() {
        feed(0f, 2000L)
        monitor.sticky = true
        feed(68f, 3000L)
        assertEquals(CameraView.SIDE, monitor.view)
        assertEquals(CameraView.SIDE, feed(0f, 6000L))
    }

    @Test fun stickySwitchesOnceTheNewViewHeld() {
        feed(0f, 2000L)
        monitor.sticky = true
        // The window median flips after about 1.5 s, then the candidate must hold 4 s.
        assertEquals(CameraView.SIDE, feed(68f, 4500L))
        assertEquals(CameraView.FRONT, feed(68f, 2000L))
    }

    @Test fun lostPlayerKeepsTheViewAndRestartsTheCandidateClock() {
        feed(0f, 2000L)
        monitor.sticky = true
        feed(68f, 4000L)
        nowMs += 5000L // player left the frame
        assertEquals(CameraView.SIDE, monitor.onFrame(emptyList(), nowMs))
        assertNull(monitor.angleDeg)
        assertEquals(CameraView.SIDE, feed(68f, 4000L))
        assertEquals(CameraView.FRONT, feed(68f, 2000L))
    }

    @Test fun resetForgetsTheViewAndStickiness() {
        feed(0f, 2000L)
        monitor.sticky = true
        monitor.reset()
        assertNull(monitor.view)
        assertEquals(false, monitor.sticky)
    }
}
