package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegsNotSeenTrackerTest {

    private val tracker = LegsNotSeenTracker()

    private fun rep(knee: Boolean, view: CameraView? = CameraView.SIDE, placementOk: Boolean = true) = RepEvent(
        atMs = 1000L,
        startMs = 0L,
        peakMs = 500L,
        cueCount = 0,
        placementOk = placementOk,
        metrics = if (knee) mapOf(DrillMetrics.METRIC_KNEE_BEND to 130.0) else emptyMap(),
        cameraView = view
    )

    @Test fun twoSideStrokesWithoutKneeInARowRaiseIt() {
        assertFalse(tracker.onRep(rep(knee = false), kneeWanted = true))
        assertTrue(tracker.onRep(rep(knee = false), kneeWanted = true))
        assertTrue(tracker.legsNotSeen)
    }

    @Test fun nullViewCountsAsSideAndExcludedStrokesCount() {
        tracker.onRep(rep(knee = false, view = null, placementOk = false), kneeWanted = true)
        assertTrue(tracker.onRep(rep(knee = false, view = null, placementOk = false), kneeWanted = true))
    }

    @Test fun oneStrokeWithKneeClearsAtOnce() {
        repeat(3) { tracker.onRep(rep(knee = false), kneeWanted = true) }
        assertFalse(tracker.onRep(rep(knee = true), kneeWanted = true))
        assertFalse(tracker.onRep(rep(knee = false), kneeWanted = true), "the count restarts")
    }

    @Test fun otherViewsClearCountAndState() {
        for (view in CameraView.entries.filter { it != CameraView.SIDE }) {
            repeat(2) { tracker.onRep(rep(knee = false), kneeWanted = true) }
            assertFalse(tracker.onRep(rep(knee = false, view = view), kneeWanted = true), "$view")
            assertFalse(tracker.onRep(rep(knee = false), kneeWanted = true), "count after $view")
            tracker.reset()
        }
    }

    @Test fun kneeNotWantedClearsCountAndState() {
        repeat(2) { tracker.onRep(rep(knee = false), kneeWanted = true) }
        assertFalse(tracker.onRep(rep(knee = false), kneeWanted = false))
        assertFalse(tracker.onRep(rep(knee = false), kneeWanted = true))
    }

    @Test fun resetForgets() {
        repeat(2) { tracker.onRep(rep(knee = false), kneeWanted = true) }
        tracker.reset()
        assertEquals(false, tracker.legsNotSeen)
        assertFalse(tracker.onRep(rep(knee = false), kneeWanted = true))
    }
}
