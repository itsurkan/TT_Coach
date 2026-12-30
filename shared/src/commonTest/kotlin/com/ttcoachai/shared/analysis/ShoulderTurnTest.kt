package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Synthetic chained stroke: starts in the finish pose (0 ms), backswing hold 260-440 ms, peak at 500 ms,
 * highest wrist (finish) at 700 ms, end at 900 ms. Torso length is 0.3.
 */
class ShoulderTurnTest {

    private val torso = 0.3f

    /** Piecewise-linear interpolation over (ms, value) knots. */
    private fun interpolate(t: Long, knots: List<Pair<Long, Float>>): Float {
        if (t <= knots.first().first) return knots.first().second
        for ((a, b) in knots.zipWithNext()) {
            if (t <= b.first) return a.second + (b.second - a.second) * (t - a.first) / (b.first - a.first)
        }
        return knots.last().second
    }

    private val turning = { t: Long ->
        interpolate(t, listOf(0L to 30f, 80L to 30f, 260L to -25f, 440L to -25f, 600L to 30f, 900L to 30f))
    }

    private fun frames(intervalMs: Long, angleAt: (Long) -> Float): List<PoseFrame2D> =
        (0..(900L / intervalMs).toInt()).map { i ->
            val t = i * intervalMs
            val halfWidth = ShoulderTurn.SHOULDER_TO_TORSO * sin(angleAt(t) * (PI.toFloat() / 180f)) * torso / 2f
            val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
            kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.5f - halfWidth, 0.3f, 1f)
            kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.5f + halfWidth, 0.3f, 1f)
            kp[Coco17.LEFT_HIP] = Keypoint2D(0.48f, 0.6f, 1f)
            kp[Coco17.RIGHT_HIP] = Keypoint2D(0.52f, 0.6f, 1f)
            val wristX = interpolate(t, listOf(0L to 0.6f, 300L to 0.3f, 500L to 0.4f, 700L to 0.7f, 900L to 0.6f))
            val wristY = interpolate(t, listOf(0L to 0.4f, 300L to 0.55f, 500L to 0.5f, 700L to 0.2f, 900L to 0.4f))
            kp[Coco17.RIGHT_WRIST] = Keypoint2D(wristX, wristY, 1f)
            PoseFrame2D(frameIndex = i, timestampMs = t, keypoints = kp)
        }

    private fun stroke(intervalMs: Long) = Stroke2D(
        strokeIndex = 0,
        startFrame = 0,
        peakFrame = (500L / intervalMs).toInt(),
        endFrame = (900L / intervalMs).toInt(),
        peakSpeed = 3f
    )

    private fun turn(
        frames: List<PoseFrame2D>,
        intervalMs: Long = 17L,
        handedness: Handedness = Handedness.RIGHT,
        xScale: Float = 1f
    ): Double? = ShoulderTurn.compute(frames, stroke(intervalMs), handedness, xScale)

    private fun List<PoseFrame2D>.mapKeypoints(transform: (Int, List<Keypoint2D>) -> List<Keypoint2D>) =
        map { it.copy(keypoints = transform(it.frameIndex, it.keypoints)) }

    private fun List<PoseFrame2D>.gate(vararg joints: Int, onlyFrame: (Int) -> Boolean = { true }) =
        mapKeypoints { i, kp ->
            if (!onlyFrame(i)) kp else kp.mapIndexed { j, p -> if (j in joints) p.copy(score = 0.1f) else p }
        }

    @Test
    fun chainedStrokeStartingInTheFinishPoseGivesTheFullTurn() {
        val value = assertNotNull(turn(frames(17L, turning)))
        assertEquals(55.0, value, 1.0)
    }

    @Test
    fun strokeWithoutTurnGivesAboutZero() {
        assertEquals(0.0, assertNotNull(turn(frames(17L) { 30f })), 0.5)
    }

    @Test
    fun xScaleIsApplied() {
        val narrowed = frames(17L, turning).mapKeypoints { _, kp -> kp.map { it.copy(x = it.x / 2f) } }
        assertEquals(55.0, assertNotNull(turn(narrowed, xScale = 2f)), 1.0)
    }

    @Test
    fun mirroredCameraSideAndLeftHanderGiveTheSameValue() {
        val original = frames(17L, turning)
        val expected = assertNotNull(turn(original))
        val mirrored = original.mapKeypoints { _, kp -> kp.map { it.copy(x = 1f - it.x) } }
        assertEquals(expected, assertNotNull(turn(mirrored)), 0.01)
        // A left-hander is the mirror image with left and right joints swapped (COCO pairs are 2k-1, 2k).
        val leftHanded = mirrored.mapKeypoints { _, kp ->
            kp.indices.map { j -> kp[if (j == 0) 0 else if (j % 2 == 1) j + 1 else j - 1] }
        }
        assertEquals(expected, assertNotNull(turn(leftHanded, handedness = Handedness.LEFT)), 0.01)
    }

    @Test
    fun oneFrameSpikeIsOutvoted() {
        val spiked = frames(17L) { t -> if (t == 204L) -50f else 30f }
        assertEquals(0.0, assertNotNull(turn(spiked)), 0.5)
    }

    @Test
    fun missingHipsOrShouldersGiveNoValue() {
        val all = frames(17L, turning)
        assertNull(turn(all.gate(Coco17.LEFT_HIP)))
        assertNull(turn(all.gate(Coco17.RIGHT_SHOULDER)))
    }

    @Test
    fun fewerThanThreeUsableBackswingFramesGiveNoValue() {
        val gated = frames(17L, turning).gate(Coco17.LEFT_SHOULDER, onlyFrame = { it in 2..stroke(17L).peakFrame })
        assertNull(turn(gated))
    }

    @Test
    fun degenerateTorsoGivesNoValue() {
        val flat = frames(17L, turning).mapKeypoints { _, kp ->
            kp.mapIndexed { j, p ->
                if (j == Coco17.LEFT_HIP || j == Coco17.RIGHT_HIP) Keypoint2D(0.5f, 0.3f, 1f) else p
            }
        }
        assertNull(turn(flat))
    }

    @Test
    fun sameResultAt17And34Ms() {
        val fine = assertNotNull(turn(frames(17L, turning), 17L))
        val coarse = assertNotNull(turn(frames(34L, turning), 34L))
        assertTrue(abs(fine - coarse) <= 1.0, "17 ms $fine vs 34 ms $coarse")
    }
}
