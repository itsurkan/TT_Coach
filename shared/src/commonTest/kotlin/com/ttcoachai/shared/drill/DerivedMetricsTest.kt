package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.ShoulderTurn
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/**
 * Synthetic-frame fixture: RIGHT-handed stroke, startFrame=5, peakFrame=15, endFrame=25,
 * intervalMs=17L.
 *
 * - Peak window [11,19]: shoulder-elbow-wrist angle = 90 deg.
 * - End window [21,29]: shoulder-elbow-wrist angle = 150 deg — DIFFERENT from the peak window,
 *   so a test asserting the endFrame value proves [DerivedMetrics.merge] did not accidentally
 *   sample the peak.
 * - Shoulder width: narrow (0.1) for i < 10, wide (0.4) for i >= 10.
 * - Frames 0-10 and 20 leave WRIST at its (0.5,0.5) default (not the 90/150 deg geometry); they
 *   are outside both sampled windows ([11,19] and [21,29]) so this is irrelevant to the assertions.
 */
class DerivedMetricsTest {

    private val intervalMs = 17L
    private val xScale = 1f

    private fun baseKeypoints(): MutableList<Keypoint2D> =
        MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }

    /**
     * Builds the 30-frame happy-path fixture.
     *
     * RIGHT_SHOULDER doubles as both an elbow-angle joint AND a shoulder-width endpoint, so its
     * x is driven by the width scheme (narrow 0.1 for i<10, wide 0.4 for i>=10) and ELBOW.x is
     * anchored to the same x — this keeps the elbow->shoulder vector a constant (0, -0.2)
     * regardless of which width band the frame is in, so the elbow-angle geometry below is
     * unaffected by the width scheme. WRIST is then placed relative to ELBOW to produce a
     * shoulder-elbow-wrist angle of exactly 90 deg in the peak window [11,19] and 150 deg in the
     * end window [21,29] — a different, unambiguous angle proves [DerivedMetrics.merge] samples
     * endFrame, not peakFrame. Frames outside both windows (0-10, 20) leave WRIST at its
     * (0.5,0.5) default; they aren't sampled by any assertion.
     *
     * [endArmScore] lets the gated test degrade the end-window WRIST score below
     * [com.ttcoachai.shared.analysis.AngleCalculations2D.DEFAULT_MIN_SCORE] while leaving shoulder
     * width untouched.
     */
    private fun buildFrames(endArmScore: Float = 1f): List<PoseFrame2D> = (0 until 30).map { i ->
        val kp = baseKeypoints()
        val narrow = i < 10
        val leftX = if (narrow) 0.45f else 0.3f
        val elbowX = if (narrow) 0.55f else 0.7f // also the RIGHT_SHOULDER x (width endpoint)
        val elbowY = 0.5f
        kp[Coco17.LEFT_SHOULDER] = Keypoint2D(leftX, 0.5f, 1f)
        kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(elbowX, elbowY - 0.2f, 1f)
        kp[Coco17.RIGHT_ELBOW] = Keypoint2D(elbowX, elbowY, 1f)
        when (i) {
            in 11..19 -> kp[Coco17.RIGHT_WRIST] = Keypoint2D(elbowX + 0.2f, elbowY, 1f) // 90 deg
            in 21..29 -> kp[Coco17.RIGHT_WRIST] = Keypoint2D(elbowX + 0.1f, elbowY + 0.1732f, endArmScore) // 150 deg
        }
        PoseFrame2D(frameIndex = i, timestampMs = i * intervalMs, keypoints = kp)
    }

    private fun stroke(peakSpeed: Float = 3.2f) = Stroke2D(
        strokeIndex = 0,
        startFrame = 5,
        peakFrame = 15,
        endFrame = 25,
        peakSpeed = peakSpeed
    )

    @Test
    fun mergeDoesNotProduceFollowThrough() {
        val result = DerivedMetrics.merge(buildFrames(), stroke(), Handedness.RIGHT, xScale)
        assertFalse(result.containsKey(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D))
    }

    @Test
    fun strokeSpeedEqualsPeakSpeed() {
        val frames = buildFrames()
        val s = stroke(peakSpeed = 4.75f)
        val result = DerivedMetrics.merge(frames, s, Handedness.RIGHT, xScale)

        assertEquals(s.peakSpeed.toDouble(), result[DrillMetrics.METRIC_STROKE_SPEED])
    }

    @Test
    fun shoulderTurnComesFromShoulderTurn() {
        val frames = buildFrames()
        val result = DerivedMetrics.merge(frames, stroke(), Handedness.RIGHT, xScale)

        val expected = assertNotNull(ShoulderTurn.compute(frames, stroke(), Handedness.RIGHT, xScale))
        assertEquals(expected, result[DrillMetrics.METRIC_SHOULDER_TURN])
    }

    @Test
    fun happyPathReturnsExactlyTwoKeys() {
        val result = DerivedMetrics.merge(buildFrames(), stroke(), Handedness.RIGHT, xScale)
        assertEquals(setOf(DrillMetrics.METRIC_STROKE_SPEED, DrillMetrics.METRIC_SHOULDER_TURN), result.keys)
    }
}
