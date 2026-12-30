package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.headSkeleton
import com.ttcoachai.shared.models.Keypoint2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewPlacementTrackerTest {

    private var nowMs = 0L
    private val tracker = ViewPlacementTracker(aspectRatio = 1f)

    private fun feed(kp: List<Keypoint2D>, durationMs: Long): ViewStatus {
        var status = tracker.status
        repeat((durationMs / 100L).toInt()) {
            status = tracker.onFrame(kp, nowMs)
            nowMs += 100L
        }
        return status
    }

    @Test fun startsAfterTheSameStatusHeld() {
        assertEquals(ViewStatus.UNKNOWN, feed(headSkeleton(0f), 1000L))
        assertTrue(tracker.allowsFeedback)
        assertEquals(ViewStatus.SIDE, feed(headSkeleton(0f), 1000L))
        assertFalse(tracker.isStarted)
        feed(headSkeleton(0f), 1500L)
        assertTrue(tracker.isStarted)
    }

    @Test fun frontViewsStartToo() {
        assertEquals(ViewStatus.FRONT_45, feed(headSkeleton(36f), 3500L))
        assertEquals(CameraView.FRONT_45, tracker.view)
        assertTrue(tracker.isStarted)
        assertTrue(tracker.allowsFeedback)
    }

    @Test fun changeOfStatusRestartsTheHold() {
        val slow = ViewPlacementTracker(aspectRatio = 1f, holdMs = 3000L)
        var t = 0L
        fun feedSlow(angle: Float, durationMs: Long) = repeat((durationMs / 100L).toInt()) {
            slow.onFrame(headSkeleton(angle), t)
            t += 100L
        }
        feedSlow(0f, 2600L) // SIDE from 1.5 s; the window keeps it until about 4 s
        feedSlow(68f, 2000L)
        assertEquals(ViewStatus.FRONT, slow.status)
        assertFalse(slow.isStarted, "SIDE and FRONT time must not add up")
        feedSlow(68f, 3000L)
        assertTrue(slow.isStarted)
    }

    @Test fun behindNeverStartsAndBlocksFeedback() {
        assertEquals(ViewStatus.BEHIND, feed(headSkeleton(-60f), 6000L))
        assertFalse(tracker.isStarted)
        assertFalse(tracker.allowsFeedback)
    }

    @Test fun headSaysSideButShouldersDoNotIsUnclear() {
        val wideShoulders = headSkeleton(0f, shoulderSepX = 0.2f)
        assertEquals(ViewStatus.UNCLEAR, feed(wideShoulders, 6000L))
        assertFalse(tracker.isStarted)
        assertFalse(tracker.allowsFeedback)
    }

    @Test fun wideShouldersAreExpectedFromTheFront() {
        assertEquals(ViewStatus.FRONT, feed(headSkeleton(68f, shoulderSepX = 0.2f), 4000L))
        assertTrue(tracker.isStarted)
    }

    @Test fun afterTheStartTheViewIsSticky() {
        feed(headSkeleton(0f), 4000L)
        assertTrue(tracker.isStarted)
        assertEquals(ViewStatus.SIDE, feed(headSkeleton(68f), 3000L))
        assertEquals(ViewStatus.FRONT, feed(headSkeleton(68f), 4000L))
        assertTrue(tracker.isStarted)
    }

    @Test fun bypassStartsAndMakesTheViewSticky() {
        tracker.bypass()
        assertTrue(tracker.isStarted)
        assertEquals(ViewStatus.SIDE, feed(headSkeleton(0f), 2000L)) // first verdict is taken at once
        assertEquals(ViewStatus.SIDE, feed(headSkeleton(68f), 3000L))
    }
}
