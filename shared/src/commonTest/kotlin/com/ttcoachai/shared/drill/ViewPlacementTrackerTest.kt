package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.headSkeleton
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewPlacementTrackerTest {

    private var nowMs = 0L
    private val tracker = ViewPlacementTracker(aspectRatio = 1f, handedness = Handedness.RIGHT)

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
        val slow = ViewPlacementTracker(aspectRatio = 1f, handedness = Handedness.RIGHT, holdMs = 3000L)
        var t = 0L
        fun feedSlow(angle: Float, durationMs: Long) = repeat((durationMs / 100L).toInt()) {
            slow.onFrame(headSkeleton(angle), t)
            t += 100L
        }
        feedSlow(0f, 1700L) // SIDE from 1.5 s; the window keeps it until about 4 s
        feedSlow(68f, 3000L)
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

    @Test fun theShouldersDecideNotAHeadTurnedToThePhone() {
        assertEquals(ViewStatus.SIDE, feed(headSkeleton(68f, chestDeg = 0f), 6000L))
        assertTrue(tracker.allowsFeedback)
        assertTrue(tracker.isStarted)
    }

    private val facingPhone = headSkeleton(68f)

    private fun confirmedSide() {
        feed(headSkeleton(0f), 4000L)
        assertTrue(tracker.isStarted)
        tracker.onStroke(0f)
        tracker.onStroke(0f)
    }

    @Test fun startingWhileFacingThePhoneIsCorrectedByTheStrokes() {
        assertEquals(ViewStatus.FRONT, feed(facingPhone, 6000L))
        assertTrue(tracker.isStarted)
        feed(headSkeleton(0f), 1000L)
        tracker.onStroke(0f)
        feed(headSkeleton(0f), 2000L)
        assertEquals(CameraView.SIDE, tracker.onStroke(0f))
        assertEquals(ViewStatus.SIDE, tracker.status)
        assertTrue(tracker.allowsFeedback)
    }

    @Test fun beforeTwoFittingStrokesTheViewFollowsAfterTheStartAndAfterBypass() {
        feed(headSkeleton(0f), 4000L)
        assertEquals(ViewStatus.FRONT, feed(headSkeleton(68f), 3000L))
        val bypassed = ViewPlacementTracker(aspectRatio = 1f, handedness = Handedness.RIGHT)
        bypassed.bypass()
        assertTrue(bypassed.isStarted)
        repeat(30) { bypassed.onFrame(headSkeleton(0f), it * 100L) }
        repeat(30) { bypassed.onFrame(headSkeleton(68f), 3000L + it * 100L) }
        assertEquals(CameraView.FRONT, bypassed.view)
    }

    @Test fun confirmedSideSurvivesFacingThePhoneWithoutStrokes() {
        confirmedSide()
        assertEquals(ViewStatus.SIDE, feed(facingPhone, 12_000L))
        assertEquals(CameraView.SIDE, tracker.view)
        assertTrue(tracker.allowsFeedback)
    }

    @Test fun movedPhoneNeedsFourSecondsAndTwoFittingStrokes() {
        confirmedSide()
        feed(headSkeleton(36f), 4000L) // the window flips after about 1.5 s: too early
        tracker.onStroke(36f)
        assertEquals(CameraView.SIDE, tracker.onStroke(36f))
        tracker.onStroke(0f)
        feed(headSkeleton(36f), 3000L)
        assertEquals(CameraView.SIDE, tracker.onStroke(36f)) // only one stroke fits
        assertEquals(CameraView.FRONT_45, tracker.onStroke(36f))
        assertEquals(ViewStatus.FRONT_45, tracker.status)
    }

    @Test fun oddStrokesWithAnUnchangedWindowChangeNothing() {
        confirmedSide()
        feed(headSkeleton(0f), 6000L)
        tracker.onStroke(68f)
        assertEquals(CameraView.SIDE, tracker.onStroke(68f))
        assertEquals(ViewStatus.SIDE, tracker.status)
    }

    @Test fun strokeWithoutAnAngleChangesNothing() {
        confirmedSide()
        feed(headSkeleton(36f), 7000L)
        tracker.onStroke(36f)
        assertEquals(CameraView.SIDE, tracker.onStroke(null))
        assertEquals(CameraView.FRONT_45, tracker.onStroke(36f))
    }

    @Test fun doesNotStartFromAViewWithoutCuesUntilItHasCuesOrIsBypassed() {
        var frontCues = false
        fun tracker() = ViewPlacementTracker(aspectRatio = 1f, handedness = Handedness.RIGHT) {
            it != CameraView.FRONT || frontCues
        }
        var t = 0L
        fun ViewPlacementTracker.feedFront(durationMs: Long) = repeat((durationMs / 100L).toInt()) {
            onFrame(headSkeleton(68f), t)
            t += 100L
        }
        val held = tracker()
        held.feedFront(6000L)
        assertEquals(ViewStatus.FRONT, held.status)
        assertFalse(held.isStarted)
        assertFalse(held.allowsFeedback)
        val bypassed = tracker()
        bypassed.bypass()
        assertTrue(bypassed.isStarted)

        frontCues = true
        assertTrue(held.allowsFeedback)
        held.feedFront(1000L)
        assertFalse(held.isStarted, "the hold starts when the view gets cues")
        held.feedFront(1000L)
        assertTrue(held.isStarted)
    }
}
