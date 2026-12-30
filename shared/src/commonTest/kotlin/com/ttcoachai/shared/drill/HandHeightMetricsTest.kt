package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandHeightMetricsTest {

    /** Shoulders at y 0.30, hips at y 0.55 (torso 0.25); the hitting wrist at [wristY]. */
    private fun frame(i: Int, wristY: Float, hipScore: Float = 1f, armScore: Float = 1f, hand: Handedness = Handedness.RIGHT): PoseFrame2D {
        val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
        kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.49f, 0.30f, 1f)
        kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.51f, 0.30f, 1f)
        kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, hipScore)
        kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, hipScore)
        val right = hand == Handedness.RIGHT
        kp[if (right) Coco17.RIGHT_ELBOW else Coco17.LEFT_ELBOW] = Keypoint2D(0.55f, 0.45f, armScore)
        kp[if (right) Coco17.RIGHT_WRIST else Coco17.LEFT_WRIST] = Keypoint2D(0.6f, wristY, armScore)
        return PoseFrame2D(i, i * 100L, kp)
    }

    // Wrist: down to 0.60 before the peak (frame 5), up to 0.25 after it.
    private val wristYs = listOf(0.50f, 0.50f, 0.55f, 0.60f, 0.55f, 0.45f, 0.35f, 0.25f, 0.30f, 0.40f, 0.45f, 0.45f)
    private val stroke = Stroke2D(strokeIndex = 0, startFrame = 2, peakFrame = 5, endFrame = 8, peakSpeed = 1f)

    private fun compute(frames: List<PoseFrame2D>, hand: Handedness = Handedness.RIGHT) =
        HandHeightMetrics.compute(frames, stroke, hand, aspectRatio = 1f)

    @Test fun heightsAreInTorsoLengths() {
        for (hand in Handedness.entries) {
            val m = compute(wristYs.mapIndexed { i, y -> frame(i, y, hand = hand) }, hand)
            assertEquals((0.30 - 0.25) / 0.25, m.getValue(DrillMetrics.METRIC_FINISH_HEIGHT), 1e-4)
            assertEquals((0.55 - 0.60) / 0.25, m.getValue(DrillMetrics.METRIC_START_HEIGHT), 1e-4)
        }
    }

    @Test fun framesOutsideTheStrokeWindowAreIgnored() {
        // Frame 0 is 200 ms before the start, frame 11 is 300 ms after the end.
        val ys = wristYs.toMutableList().also { it[0] = 0.90f; it[11] = 0.05f }
        val m = compute(ys.mapIndexed { i, y -> frame(i, y) })
        assertEquals(-0.2, m.getValue(DrillMetrics.METRIC_START_HEIGHT), 1e-4)
        assertEquals(0.2, m.getValue(DrillMetrics.METRIC_FINISH_HEIGHT), 1e-4)
    }

    @Test fun hiddenArmAfterThePeakLeavesOnlyTheStartHeight() {
        val m = compute(wristYs.mapIndexed { i, y -> frame(i, y, armScore = if (i >= 5) 0.1f else 1f) })
        assertTrue(DrillMetrics.METRIC_START_HEIGHT in m)
        assertFalse(DrillMetrics.METRIC_FINISH_HEIGHT in m)
    }

    @Test fun tooFewTorsoFramesGiveNothing() {
        val m = compute(wristYs.mapIndexed { i, y -> frame(i, y, hipScore = if (i < 4) 1f else 0.1f) })
        assertTrue(m.isEmpty())
    }

    @Test fun handHeightsStayOutOfTheCalibratedKeys() {
        for (key in DrillMetrics.HAND_HEIGHT_KEYS) {
            assertFalse(key in DrillMetrics.ALL_KEYS)
            assertFalse(key in DrillMetrics.KEYFRAME_KEYS)
        }
        val frames = wristYs.mapIndexed { i, y -> frame(i, y) }
        val computed = StrokeMetrics.compute(frames, stroke, Handedness.RIGHT, 1f, 100L)
        assertTrue(DrillMetrics.HAND_HEIGHT_KEYS.none { it in computed })
    }
}
