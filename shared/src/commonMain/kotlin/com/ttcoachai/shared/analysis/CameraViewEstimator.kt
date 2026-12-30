package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Where the camera stands relative to the player. */
enum class CameraView { SIDE, FRONT_45, FRONT, BEHIND }

/**
 * Finds the camera side from the head: the nose sticks out of the line between the ears when the
 * head is seen from the side, and the ears move apart when it is seen from the front or back.
 * Angle: 0 = side, positive = the camera is in front, negative = behind.
 *
 * Shoulders and hips (the torso length used as the unit) must score at least `minScore`.
 * Nose and ears are NOT score-gated on purpose: from the side the far ear is always hidden and
 * has a low score, but the pose model still places it well enough.
 */
object CameraViewEstimator {

    /** Nose offset from mid-ears and ear separation, each as a fraction of the head's own size. */
    data class HeadSample(val forward: Float, val lateral: Float)

    /** Nose ahead of mid-ears, in torso lengths, of a head seen exactly from the side. */
    const val NOSE_TO_TORSO_RATIO = 0.115f

    /** Ear-to-ear width, in torso lengths, of a head seen exactly from the front. */
    const val EARS_TO_TORSO_RATIO = 0.155f

    /** A player in stance looks a bit towards the front side; this is subtracted from the angle. */
    const val ZERO_OFFSET_DEG = 22f

    private const val BEHIND_BELOW_DEG = -22f
    private const val FRONT_45_FROM_DEG = 25f
    private const val FRONT_FROM_DEG = 50f
    private const val MIN_TORSO_LEN = 1e-3f
    private const val RAD_TO_DEG = (180.0 / PI).toFloat()

    fun headSample(
        keypoints: List<Keypoint2D>,
        aspectRatio: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): HeadSample? {
        fun scored(i: Int) = keypoints.getOrNull(i)?.takeIf { it.score >= minScore }
        val ls = scored(Coco17.LEFT_SHOULDER) ?: return null
        val rs = scored(Coco17.RIGHT_SHOULDER) ?: return null
        val lh = scored(Coco17.LEFT_HIP) ?: return null
        val rh = scored(Coco17.RIGHT_HIP) ?: return null
        val nose = keypoints.getOrNull(Coco17.NOSE) ?: return null
        val le = keypoints.getOrNull(Coco17.LEFT_EAR) ?: return null
        val re = keypoints.getOrNull(Coco17.RIGHT_EAR) ?: return null

        val torso = hypot(
            ((ls.x + rs.x) / 2f - (lh.x + rh.x) / 2f) * aspectRatio,
            (ls.y + rs.y) / 2f - (lh.y + rh.y) / 2f
        )
        if (torso < MIN_TORSO_LEN) return null

        return HeadSample(
            forward = (nose.x - (le.x + re.x) / 2f) * aspectRatio / NOSE_TO_TORSO_RATIO / torso,
            lateral = (le.x - re.x) * aspectRatio / EARS_TO_TORSO_RATIO / torso
        )
    }

    /** Camera angle from the medians of [samples]; null when there is nothing to measure. */
    fun angleDeg(samples: List<HeadSample>): Float? {
        if (samples.isEmpty()) return null
        val forward = abs(median(samples.map { it.forward }))
        val lateral = median(samples.map { it.lateral })
        if (forward == 0f && lateral == 0f) return null
        return 90f - atan2(forward, lateral) * RAD_TO_DEG - ZERO_OFFSET_DEG
    }

    /** Angle over the frames from [lookbackMs] before the stroke to the stroke end. */
    fun estimateForStroke(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        aspectRatio: Float,
        lookbackMs: Long = 1000L,
        minSamples: Int = 6
    ): Float? {
        val from = frames[stroke.startFrame].timestampMs - lookbackMs
        val until = frames[stroke.endFrame].timestampMs
        val samples = frames.asSequence()
            .filter { it.timestampMs in from..until }
            .mapNotNull { headSample(it.keypoints, aspectRatio) }
            .toList()
        return if (samples.size < minSamples) null else angleDeg(samples)
    }

    fun classify(angleDeg: Float): CameraView = when {
        angleDeg < BEHIND_BELOW_DEG -> CameraView.BEHIND
        angleDeg < FRONT_45_FROM_DEG -> CameraView.SIDE
        angleDeg < FRONT_FROM_DEG -> CameraView.FRONT_45
        else -> CameraView.FRONT
    }

    /** True when [angleDeg] is inside the bounds of [view], widened by [slackDeg] on both ends. */
    fun isConsistent(angleDeg: Float, view: CameraView, slackDeg: Float = 10f): Boolean {
        val (low, high) = when (view) {
            CameraView.BEHIND -> Float.NEGATIVE_INFINITY to BEHIND_BELOW_DEG
            CameraView.SIDE -> BEHIND_BELOW_DEG to FRONT_45_FROM_DEG
            CameraView.FRONT_45 -> FRONT_45_FROM_DEG to FRONT_FROM_DEG
            CameraView.FRONT -> FRONT_FROM_DEG to Float.POSITIVE_INFINITY
        }
        return angleDeg >= low - slackDeg && angleDeg <= high + slackDeg
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2f
    }
}
