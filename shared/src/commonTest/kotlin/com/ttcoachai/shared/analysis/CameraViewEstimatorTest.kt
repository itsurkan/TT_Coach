package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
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

    private fun angleOf(angle: Float, facing: Float = 1f): Float {
        val sample = CameraViewEstimator.headSample(headSkeleton(angle, facing), aspectRatio = 1f)
        assertNotNull(sample)
        return CameraViewEstimator.angleDeg(listOf(sample))!!
    }

    @Test fun angleHasTheSignOfTheCameraSideForBothFacings() {
        for (facing in listOf(1f, -1f)) {
            for (angle in listOf(-60f, -10f, 0f, 36f, 45f, 68f)) {
                assertEquals(angle, angleOf(angle, facing), 0.5f, "angle $angle facing $facing")
            }
        }
    }

    @Test fun classifyBoundaries() {
        assertEquals(CameraView.BEHIND, CameraViewEstimator.classify(-22.1f))
        assertEquals(CameraView.SIDE, CameraViewEstimator.classify(-22f))
        assertEquals(CameraView.SIDE, CameraViewEstimator.classify(24.9f))
        assertEquals(CameraView.FRONT_45, CameraViewEstimator.classify(25f))
        assertEquals(CameraView.FRONT_45, CameraViewEstimator.classify(49.9f))
        assertEquals(CameraView.FRONT, CameraViewEstimator.classify(50f))
    }

    @Test fun consistencyWidensTheViewBoundsBySlack() {
        assertTrue(CameraViewEstimator.isConsistent(34f, CameraView.SIDE))
        assertFalse(CameraViewEstimator.isConsistent(36f, CameraView.SIDE))
        assertTrue(CameraViewEstimator.isConsistent(-31f, CameraView.SIDE))
        assertFalse(CameraViewEstimator.isConsistent(-33f, CameraView.SIDE))
        assertTrue(CameraViewEstimator.isConsistent(16f, CameraView.FRONT_45))
        assertFalse(CameraViewEstimator.isConsistent(14f, CameraView.FRONT_45))
        assertTrue(CameraViewEstimator.isConsistent(41f, CameraView.FRONT))
        assertTrue(CameraViewEstimator.isConsistent(90f, CameraView.FRONT))
        assertFalse(CameraViewEstimator.isConsistent(39f, CameraView.FRONT))
        assertTrue(CameraViewEstimator.isConsistent(-90f, CameraView.BEHIND))
        assertFalse(CameraViewEstimator.isConsistent(-11f, CameraView.BEHIND))
        assertFalse(CameraViewEstimator.isConsistent(31f, CameraView.SIDE, slackDeg = 4f))
    }

    @Test fun xIsScaledByAspectRatio() {
        val kp = headSkeleton(30f)
        val narrow = CameraViewEstimator.headSample(kp, aspectRatio = 0.5f)!!
        val wide = CameraViewEstimator.headSample(kp, aspectRatio = 1f)!!
        assertEquals(wide.lateral * 0.5f, narrow.lateral, 0.01f)
    }

    @Test fun headPointsAreNotScoreGatedButTorsoPointsAre() {
        val hiddenEar = headSkeleton(0f).toMutableList()
        hiddenEar[Coco17.LEFT_EAR] = hiddenEar[Coco17.LEFT_EAR].copy(score = 0.01f)
        assertNotNull(CameraViewEstimator.headSample(hiddenEar, 1f))

        val hiddenHip = headSkeleton(0f).toMutableList()
        hiddenHip[Coco17.LEFT_HIP] = hiddenHip[Coco17.LEFT_HIP].copy(score = 0.01f)
        assertNull(CameraViewEstimator.headSample(hiddenHip, 1f))
    }

    @Test fun degenerateInputsGiveNull() {
        assertNull(CameraViewEstimator.headSample(emptyList(), 1f))
        assertNull(CameraViewEstimator.headSample(List(17) { Keypoint2D(0.5f, 0.5f, 1f) }, 1f))
        assertNull(CameraViewEstimator.angleDeg(emptyList()))
        assertNull(CameraViewEstimator.angleDeg(listOf(CameraViewEstimator.HeadSample(0f, 0f))))
    }

    @Test fun angleUsesMediansSoOneBadFrameDoesNotMoveIt() {
        val good = CameraViewEstimator.headSample(headSkeleton(0f), 1f)!!
        val bad = CameraViewEstimator.headSample(headSkeleton(68f), 1f)!!
        assertEquals(0f, CameraViewEstimator.angleDeg(listOf(good, good, bad))!!, 0.5f)
    }

    private fun frames(count: Int, intervalMs: Long, angle: (Int) -> Float) =
        List(count) { PoseFrame2D(it, it * intervalMs, headSkeleton(angle(it))) }

    @Test fun strokeEstimateUsesLookbackByTimestampUpToStrokeEnd() {
        // 0..1900 ms behind, 2000..3000 ms side, after the stroke front.
        val f = frames(40, 100L) { if (it < 20) -60f else if (it <= 30) 0f else 68f }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 30, peakFrame = 30, endFrame = 30, peakSpeed = 1f)
        assertEquals(0f, CameraViewEstimator.estimateForStroke(f, stroke, 1f)!!, 0.5f)
    }

    @Test fun strokeEstimateNeedsMinSamples() {
        val f = frames(5, 100L) { 0f }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 0, peakFrame = 2, endFrame = 4, peakSpeed = 1f)
        assertNull(CameraViewEstimator.estimateForStroke(f, stroke, 1f))
        assertNotNull(CameraViewEstimator.estimateForStroke(f, stroke, 1f, minSamples = 5))
    }
}
