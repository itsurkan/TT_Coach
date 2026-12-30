package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Synthetic right-handed rig, 25 frames (default @20ms), stroke 0/10/20; key-frame window = +-100 ms.
 * Whole body is translated by ox(i) (all angles are translation-invariant) so the wind-up frame
 * (min wrist x for this rightward stroke) is controllable independent of the elbow angle:
 * frames 2..4 are the wind-up (first = 2); frames 0..9 carry the wind-up elbow, 10..24 the finish elbow;
 * the wrist y is minimal from frame 10 on (finish = first such frame at/after contact).
 * Elbow angle theta: shoulder (0.5,0.3), elbow (0.5,0.5), wrist = elbow + 0.2*(-sin t, -cos t).
 * Hip x offset h: windup h=0.4 -> shoulder/torso 45 deg, knee 116.57; finish h=0.1 -> 14.04 / 153.43.
 */
class KeyFrameMetricsTest {
    private val stroke = Stroke2D(0, startFrame = 0, peakFrame = 10, endFrame = 20, peakSpeed = 4f)

    private fun rad(deg: Double) = deg * kotlin.math.PI / 180.0

    private fun frames(
        windupTheta: (Int) -> Double = { 160.0 },
        finishTheta: (Int) -> Double = { 80.0 },
        wristScore: (Int) -> Float = { 0.9f },
        dtMs: Long = 20L
    ): List<PoseFrame2D> = (0 until 25).map { i ->
        val ox = when (i) { in 2..4 -> -0.3f; 10 -> 0.3f; else -> 0f }
        val theta = if (i <= 9) windupTheta(i) else finishTheta(i)
        val h = if (i <= 9) 0.4f else 0.1f
        val kp = MutableList(17) { Keypoint2D(0.5f + ox, 0.5f, 0.9f) }
        // shifted up so the ankles (y 1.1 in rig coordinates) stay inside the picture
        fun set(idx: Int, x: Float, y: Float, s: Float = 0.9f) { kp[idx] = Keypoint2D(x + ox, y - 0.15f, s) }
        set(Coco17.NOSE, 0.45f, 0.2f)
        set(Coco17.LEFT_SHOULDER, 0.5f, 0.3f); set(Coco17.RIGHT_SHOULDER, 0.5f, 0.3f)
        set(Coco17.RIGHT_ELBOW, 0.5f, 0.5f)
        set(Coco17.RIGHT_WRIST, (0.5 - 0.2 * sin(rad(theta))).toFloat(), (0.5 - 0.2 * cos(rad(theta))).toFloat(), wristScore(i))
        set(Coco17.LEFT_HIP, 0.5f + h, 0.7f); set(Coco17.RIGHT_HIP, 0.5f + h, 0.7f)
        set(Coco17.RIGHT_KNEE, 0.5f, 0.9f); set(Coco17.RIGHT_ANKLE, 0.5f, 1.1f)
        PoseFrame2D(i, i * dtMs, kp)
    }

    private fun extract34(f: List<PoseFrame2D>) =
        KeyFrameMetrics.extract(f, stroke, Handedness.RIGHT, 1f, 34L)

    private fun extract(f: List<PoseFrame2D>) =
        KeyFrameMetrics.extract(f, stroke, Handedness.RIGHT, 1f, 20L)

    @Test fun elbowWindupFinishAndWork() {
        val m = extract(frames())
        assertEquals(160.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
        assertEquals(80.0, m.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D), 0.5)
        assertEquals(80.0, m.getValue(DrillMetrics.METRIC_ELBOW_WORK), 1.0)
    }

    @Test fun returnsExactlyTheSixKeyframeKeys() {
        assertEquals(DrillMetrics.KEYFRAME_KEYS.toSet(), extract(frames()).keys)
    }

    @Test fun openingElbowGivesNegativeWorkAndIsPresent() {
        val m = extract(frames(windupTheta = { 90.0 }, finishTheta = { 120.0 }))
        assertEquals(90.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
        assertEquals(120.0, m.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D), 0.5)
        assertEquals(-30.0, assertNotNull(m[DrillMetrics.METRIC_ELBOW_WORK]), 1.0)
    }

    @Test fun nullWindupElbowOmitsWindupAndWorkButKeepsFollowThrough() {
        // wrist gated on frames 0..9 -> strokeDx unmeasurable -> wind-up falls back to startFrame (0),
        // whose +-1 window has no valid elbow.
        val m = extract(frames(wristScore = { if (it <= 9) 0.1f else 0.9f }))
        assertNull(m[DrillMetrics.METRIC_ELBOW_WINDUP])
        assertNull(m[DrillMetrics.METRIC_ELBOW_WORK])
        assertEquals(80.0, m.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D), 0.5)
        assertTrue(DrillMetrics.METRIC_KNEE_BEND in m)
    }

    @Test fun timeWindowMedianRejectsOneJunkFrame() {
        // one junk frame (still in sanity bounds) inside the +-100 ms window
        val m = extract(frames(windupTheta = { if (it == 3) 40.0 else 160.0 }))
        assertEquals(160.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
    }

    @Test fun twoFrameSpikeAt34msIsRejectedByTimeWindow() {
        // window = +-100 ms at 34 ms spacing = key +-2 frames; a 2-frame spike at the key frame
        // contaminated 2 of 3 samples of the old +-1 window but only 2 of 5 here.
        val m = extract34(frames(windupTheta = { if (it == 2 || it == 3) 60.0 else 160.0 }, dtMs = 34L))
        assertEquals(160.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
    }

    @Test fun threeFrameSpikeAt17msIsRejectedBecauseWindowCoversSixFrames() {
        // 100 ms / 17 ms ~ +-5 frames (clamped here to 0..7): a 3-frame spike (2 of 3 old +-1 samples) is a minority of 8.
        val m = extract(frames(windupTheta = { if (it in 2..4) 60.0 else 160.0 }, dtMs = 17L))
        assertEquals(160.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
    }

    @Test fun windowClampsAtSequenceEdgesWithoutThrowing() {
        val full = frames()
        val m = extract(full.take(9)) // finish side truncated, wind-up window clamped at index 0
        assertEquals(160.0, m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
        val tail = KeyFrameMetrics.extract(full.takeLast(6), stroke.copy(startFrame = 0, peakFrame = 2, endFrame = 5), Handedness.RIGHT, 1f, 20L)
        assertTrue(tail.isNotEmpty())
    }

    @Test fun windowUsesRealTimestampsNotIndices() {
        // frames 3..9 carry a junk elbow; frames 5..9 sit 500 ms later in time. By time only 0..4 are in
        // the window (3 good of 5 -> 160); an index window would also swallow 5..7 and flip to junk.
        val f = frames(windupTheta = { if (it >= 3) 60.0 else 160.0 }).mapIndexed { i, fr ->
            if (i in 5..9) fr.copy(timestampMs = fr.timestampMs + 500L) else fr
        }
        assertEquals(160.0, extract(f).getValue(DrillMetrics.METRIC_ELBOW_WINDUP), 0.5)
    }

    @Test fun shoulderIsReadAtFinishKneeAndTorsoAtWindup() {
        val m = extract(frames())
        assertEquals(14.04, m.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE), 0.5) // finish (windup would be 45)
        assertEquals(116.57, m.getValue(DrillMetrics.METRIC_KNEE_BEND), 0.5)     // windup (finish would be 153)
        assertEquals(45.0, m.getValue(DrillMetrics.METRIC_TORSO_LEAN), 0.5)      // windup (finish would be 14)
    }

    @Test fun outOfBoundsElbowSampleIsDroppedBeforeTheDifference() {
        // finish window 14..16: frame 15 = 10 deg (below 20 bound, also the highest wrist -> finish=15),
        // frames 14 and 16 = 80. The 10 deg sample is dropped, so follow-through = 80 (never 10 or a mix).
        val m = extract(frames(finishTheta = { if (it == 15) 10.0 else if (it == 16) 80.0 else 80.0 }))
        val ft = m.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D)
        assertEquals(80.0, ft, 0.5, "10 deg sample must be dropped, got $ft")
        assertEquals(m.getValue(DrillMetrics.METRIC_ELBOW_WINDUP) - ft, m.getValue(DrillMetrics.METRIC_ELBOW_WORK), 1e-9)
    }

    @Test fun emptyFramesYieldNothing() {
        assertTrue(KeyFrameMetrics.extract(emptyList(), stroke, Handedness.RIGHT, 1f, 20L).isEmpty())
    }
}
