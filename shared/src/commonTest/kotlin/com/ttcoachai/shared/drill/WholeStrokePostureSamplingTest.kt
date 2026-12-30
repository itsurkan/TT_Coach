package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Synthetic rig, 25 frames @20ms, stroke 2..22. The playing-side leg is straight (180 deg). The front
 * (opposite) leg angle and the torso lean depend on the frame: frames 0..5 (around the wind-up) and
 * frames 23..24 (outside the stroke) differ from the bulk of the stroke, frames 6..22.
 */
class WholeStrokePostureSamplingTest {
    private val stroke = Stroke2D(0, startFrame = 2, peakFrame = 10, endFrame = 22, peakSpeed = 4f)

    private fun rad(deg: Double) = deg * kotlin.math.PI / 180.0

    private fun frontKnee(i: Int) = when { i <= 5 -> 170.0; i <= 22 -> 100.0; else -> 70.0 }
    private fun lean(i: Int) = when { i <= 5 -> 5.0; i <= 22 -> 20.0; else -> 50.0 }

    private fun frames(handedness: Handedness, frontAnkleScore: Float = 0.9f): List<PoseFrame2D> =
        (0 until 25).map { i ->
            val right = handedness == Handedness.RIGHT
            val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 0.9f) }
            // shifted up so the ankles (y about 1.1 in rig coordinates) stay inside the picture
            fun set(idx: Int, x: Double, y: Double, s: Float = 0.9f) { kp[idx] = Keypoint2D(x.toFloat(), (y - 0.15).toFloat(), s) }
            val shoulderX = 0.5 + 0.4 * tan(rad(lean(i)))
            val wristX = if (i <= 4) 0.2 else if (i == 10) 0.8 else 0.5
            set(Coco17.NOSE, shoulderX + 0.05, 0.2)
            set(Coco17.LEFT_SHOULDER, shoulderX, 0.3); set(Coco17.RIGHT_SHOULDER, shoulderX, 0.3)
            set(Coco17.elbow(handedness), shoulderX, 0.5)
            set(Coco17.wrist(handedness), wristX, 0.6)
            set(Coco17.LEFT_HIP, 0.5, 0.7); set(Coco17.RIGHT_HIP, 0.5, 0.7)
            // playing (back) leg: straight
            set(if (right) Coco17.RIGHT_KNEE else Coco17.LEFT_KNEE, 0.5, 0.9)
            set(if (right) Coco17.RIGHT_ANKLE else Coco17.LEFT_ANKLE, 0.5, 1.1)
            // front leg: hip-knee vertical, ankle rotated to give the wanted knee angle
            val a = rad(frontKnee(i))
            set(if (right) Coco17.LEFT_KNEE else Coco17.RIGHT_KNEE, 0.5, 0.9)
            set(
                if (right) Coco17.LEFT_ANKLE else Coco17.RIGHT_ANKLE,
                0.5 + 0.2 * sin(a), 0.9 - 0.2 * cos(a), frontAnkleScore
            )
            PoseFrame2D(i, i * 20L, kp)
        }

    private fun extract(f: List<PoseFrame2D>, handedness: Handedness, sampling: PostureSampling) =
        KeyFrameMetrics.extract(f, stroke, handedness, 1f, 20L, postureSampling = sampling)

    private fun checkFrontLegMedian(handedness: Handedness) {
        val m = extract(frames(handedness), handedness, PostureSampling.WHOLE_STROKE)
        assertEquals(100.0, m.getValue(DrillMetrics.METRIC_KNEE_BEND), 0.5)
        assertEquals(20.0, m.getValue(DrillMetrics.METRIC_TORSO_LEAN), 0.5)
    }

    @Test fun rightHandedUsesLeftLegMedianOverStroke() = checkFrontLegMedian(Handedness.RIGHT)

    @Test fun leftHandedUsesRightLegMedianOverStroke() = checkFrontLegMedian(Handedness.LEFT)

    @Test fun unmeasurableFrontLegOmitsKneeWithoutWindupFallback() {
        val f = frames(Handedness.RIGHT, frontAnkleScore = 0.1f)
        assertFalse(DrillMetrics.METRIC_KNEE_BEND in extract(f, Handedness.RIGHT, PostureSampling.WHOLE_STROKE))
        // the wind-up path (playing leg) does see a knee here, so absence above proves no fallback
        assertEquals(180.0, extract(f, Handedness.RIGHT, PostureSampling.WINDUP).getValue(DrillMetrics.METRIC_KNEE_BEND), 0.5)
    }

    @Test fun otherKeysMatchWindupSampling() {
        val f = frames(Handedness.RIGHT)
        val stance = setOf(DrillMetrics.METRIC_KNEE_BEND, DrillMetrics.METRIC_TORSO_LEAN)
        assertEquals(
            extract(f, Handedness.RIGHT, PostureSampling.WINDUP) - stance,
            extract(f, Handedness.RIGHT, PostureSampling.WHOLE_STROKE) - stance
        )
    }

    @Test fun defaultEqualsExplicitWindup() {
        val f = frames(Handedness.RIGHT)
        assertEquals(
            extract(f, Handedness.RIGHT, PostureSampling.WINDUP),
            KeyFrameMetrics.extract(f, stroke, Handedness.RIGHT, 1f, 20L)
        )
    }
}
