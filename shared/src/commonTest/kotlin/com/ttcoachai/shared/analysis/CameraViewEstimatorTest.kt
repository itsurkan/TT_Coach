package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraViewEstimatorTest {

    private fun sample(head: Float, facing: Float = 1f, chest: Float = head) =
        CameraViewEstimator.viewSample(headSkeleton(head, facing, chest), aspectRatio = 1f)!!

    private fun angle(samples: List<CameraViewEstimator.ViewSample>, hand: Handedness = Handedness.RIGHT) =
        CameraViewEstimator.angleDeg(samples, hand)!!

    private fun angleOf(angle: Float, facing: Float = 1f) = angle(listOf(sample(angle, facing)))

    private fun viewOf(samples: List<CameraViewEstimator.ViewSample>, hand: Handedness = Handedness.RIGHT) =
        CameraViewEstimator.classify(angle(samples, hand))

    @Test fun angleHasTheSignOfTheCameraSideForBothFacings() {
        for (facing in listOf(1f, -1f)) {
            for (angle in listOf(-60f, -20f, 0f, 20f, 36f, 68f)) {
                assertEquals(angle, angleOf(angle, facing), 0.5f, "angle $angle facing $facing")
            }
        }
    }

    @Test fun twentyDegreesOffTheSideIsNotASideView() {
        assertEquals(CameraView.FRONT_45, viewOf(listOf(sample(20f))))
        assertEquals(CameraView.BEHIND, viewOf(listOf(sample(-20f))))
    }

    @Test fun headTurnedToThePhoneDoesNotMoveASideCamera() {
        assertEquals(CameraView.SIDE, viewOf(listOf(sample(head = 68f, chest = 0f))))
    }

    @Test fun headCanOnlyPushTheAngleTowardsTheFront() {
        assertEquals(30f, angle(listOf(sample(head = 0f, chest = 30f))), 0.5f)
        assertEquals(60f, angle(listOf(sample(head = 60f, chest = 30f))), 0.5f)
        assertEquals(-30f, angle(listOf(sample(head = 60f, chest = -30f))), 0.5f)
        val noHead = sample(head = 0f, chest = 30f).copy(forward = 0f, lateral = 0f)
        assertEquals(30f, angle(listOf(noHead)), 0.5f)
    }

    /** 7 strokes' worth of square frames and 3 of the backswing. */
    private fun cycle(facing: Float, backswingChest: Float) =
        List(7) { sample(0f, facing) } + List(3) { sample(0f, facing, chest = backswingChest) }

    @Test fun backswingTurningTheChestToTheCameraStaysSide() {
        // Camera on the hitting side: facing +x for a right-hander, -x for a left-hander.
        assertEquals(CameraView.SIDE, viewOf(cycle(1f, 35f), Handedness.RIGHT))
        assertEquals(CameraView.SIDE, viewOf(cycle(-1f, 35f), Handedness.LEFT))
    }

    @Test fun onTheOtherSideTheBackswingTurnsTheChestAway() {
        assertEquals(CameraView.SIDE, viewOf(cycle(-1f, -35f), Handedness.RIGHT))
        assertEquals(CameraView.SIDE, viewOf(cycle(1f, -35f), Handedness.LEFT))
        // Read as the hitting side, the same frames would look like a camera behind.
        assertEquals(CameraView.BEHIND, viewOf(cycle(-1f, -35f), Handedness.LEFT))
    }

    @Test fun chestUsesLinearPercentiles() {
        // Sorted sin values 0, sin40: p20 = 0.2 * sin40.
        val samples = listOf(sample(0f, chest = 0f), sample(0f, chest = 40f))
        assertEquals(7.39f, angle(samples), 0.05f)
    }

    @Test fun classifyBoundaries() {
        assertEquals(CameraView.BEHIND, CameraViewEstimator.classify(-10.1f))
        assertEquals(CameraView.SIDE, CameraViewEstimator.classify(-10f))
        assertEquals(CameraView.SIDE, CameraViewEstimator.classify(9.9f))
        assertEquals(CameraView.FRONT_45, CameraViewEstimator.classify(10f))
        assertEquals(CameraView.FRONT_45, CameraViewEstimator.classify(49.9f))
        assertEquals(CameraView.FRONT, CameraViewEstimator.classify(50f))
    }

    @Test fun consistencyUsesHalfTheSlackAtTheNarrowBounds() {
        fun fits(a: Float, v: CameraView) = CameraViewEstimator.isConsistent(a, v)
        assertTrue(fits(15f, CameraView.SIDE))
        assertFalse(fits(16f, CameraView.SIDE))
        assertTrue(fits(-15f, CameraView.SIDE))
        assertFalse(fits(-16f, CameraView.SIDE))
        assertTrue(fits(5f, CameraView.FRONT_45))
        assertFalse(fits(4f, CameraView.FRONT_45))
        assertTrue(fits(60f, CameraView.FRONT_45))
        assertFalse(fits(61f, CameraView.FRONT_45))
        assertTrue(fits(40f, CameraView.FRONT))
        assertTrue(fits(90f, CameraView.FRONT))
        assertFalse(fits(39f, CameraView.FRONT))
        assertTrue(fits(-90f, CameraView.BEHIND))
        assertTrue(fits(-5f, CameraView.BEHIND))
        assertFalse(fits(-4f, CameraView.BEHIND))
        assertFalse(CameraViewEstimator.isConsistent(13f, CameraView.SIDE, slackDeg = 4f))
        assertTrue(CameraViewEstimator.isConsistent(12f, CameraView.SIDE, slackDeg = 4f))
    }

    @Test fun xIsScaledByAspectRatio() {
        val kp = headSkeleton(30f)
        val narrow = CameraViewEstimator.viewSample(kp, aspectRatio = 0.5f)!!
        val wide = CameraViewEstimator.viewSample(kp, aspectRatio = 1f)!!
        assertEquals(wide.lateral * 0.5f, narrow.lateral, 0.01f)
    }

    @Test fun headPointsAreNotScoreGatedButTorsoPointsAre() {
        val hiddenEar = headSkeleton(0f).toMutableList()
        hiddenEar[Coco17.LEFT_EAR] = hiddenEar[Coco17.LEFT_EAR].copy(score = 0.01f)
        assertNotNull(CameraViewEstimator.viewSample(hiddenEar, 1f))

        val hiddenHip = headSkeleton(0f).toMutableList()
        hiddenHip[Coco17.LEFT_HIP] = hiddenHip[Coco17.LEFT_HIP].copy(score = 0.01f)
        assertNull(CameraViewEstimator.viewSample(hiddenHip, 1f))
    }

    @Test fun degenerateInputsGiveNull() {
        assertNull(CameraViewEstimator.viewSample(emptyList(), 1f))
        assertNull(CameraViewEstimator.viewSample(List(17) { Keypoint2D(0.5f, 0.5f, 1f) }, 1f))
        assertNull(CameraViewEstimator.angleDeg(emptyList(), Handedness.RIGHT))
    }

    @Test fun oneBadFrameDoesNotMoveIt() {
        assertEquals(0f, angle(listOf(sample(0f), sample(0f), sample(68f))), 0.5f)
    }

    private fun frames(count: Int, intervalMs: Long, angle: (Int) -> Float) =
        List(count) { PoseFrame2D(it, it * intervalMs, headSkeleton(angle(it))) }

    @Test fun strokeEstimateUsesLookbackByTimestampUpToStrokeEnd() {
        // 0..1900 ms behind, 2000..3000 ms side, after the stroke front.
        val f = frames(40, 100L) { if (it < 20) -60f else if (it <= 30) 0f else 68f }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 30, peakFrame = 30, endFrame = 30, peakSpeed = 1f)
        assertEquals(0f, CameraViewEstimator.estimateForStroke(f, stroke, 1f, Handedness.RIGHT)!!, 0.5f)
    }

    /** Stroke estimate over [total] frames of which the first [usable] have a torso. */
    private fun sparseEstimate(total: Int, usable: Int): Float? {
        val f = List(total) { PoseFrame2D(it, it * 20L, if (it < usable) headSkeleton(0f) else emptyList()) }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 0, peakFrame = total / 2, endFrame = total - 1, peakSpeed = 1f)
        return CameraViewEstimator.estimateForStroke(f, stroke, 1f, Handedness.RIGHT)
    }

    @Test fun shortStrokeWindowNeedsTwoThirdsOfItsFrames() {
        assertNotNull(sparseEstimate(total = 6, usable = 5))
        assertNotNull(sparseEstimate(total = 6, usable = 4))
        assertNull(sparseEstimate(total = 6, usable = 3))
        assertNull(sparseEstimate(total = 6, usable = 2))
    }

    @Test fun tinyStrokeWindowStillNeedsThreeSamples() {
        assertNotNull(sparseEstimate(total = 3, usable = 3))
        assertNull(sparseEstimate(total = 3, usable = 2))
        assertNull(sparseEstimate(total = 2, usable = 2))
    }

    @Test fun longStrokeWindowNeedsSixSamples() {
        assertNull(sparseEstimate(total = 45, usable = 5))
        assertNotNull(sparseEstimate(total = 45, usable = 6))
    }
}
