package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

/** Where the camera stands relative to the player. */
enum class CameraView { SIDE, FRONT_45, FRONT, BEHIND }

/**
 * Finds the camera side from the shoulders, with the head as a second witness towards the front.
 * Angle: 0 = side, positive = the camera is in front, negative = behind.
 *
 * Shoulders: how far apart they are horizontally, signed (positive = chest towards the camera).
 * The stroke itself turns the chest, so a low or high percentile picks the phase in which the chest
 * is square to the stroke line: the backswing turns it towards a camera on the hitting side (use the
 * 20th percentile) and away from one on the other side (use the 80th). The nose tells which side the
 * camera is on.
 *
 * Head: the nose sticks out of the line between the ears when the head is seen from the side, and
 * the ears move apart when it is seen from the front. It reads too loosely near the side view, so it
 * only counts once the shoulders already say the camera is past [SIDE_UP_TO_DEG], and only towards
 * the front.
 *
 * Shoulders and hips (the torso length used as the unit) must score at least `minScore`.
 * Nose and ears are NOT score-gated on purpose: from the side the far ear is always hidden and
 * has a low score, but the pose model still places it well enough.
 */
object CameraViewEstimator {

    /** One frame, each value as a fraction of its size in the view that shows it fully. */
    data class ViewSample(val forward: Float, val lateral: Float, val chest: Float)

    /** Nose ahead of mid-ears, in torso lengths, of a head seen exactly from the side. */
    const val NOSE_TO_TORSO_RATIO = 0.115f

    /** Ear-to-ear width, in torso lengths, of a head seen exactly from the front. */
    const val EARS_TO_TORSO_RATIO = 0.155f

    /** Shoulder width, in torso lengths, seen exactly from the front or back. */
    const val SHOULDERS_TO_TORSO_RATIO = CameraAngleEstimator.SHOULDER_TO_TORSO_RATIO

    /** A player in stance looks a bit towards the front side; subtracted from the head angle. */
    const val ZERO_OFFSET_DEG = 22f

    private const val BEHIND_BELOW_DEG = -10f
    private const val SIDE_UP_TO_DEG = 10f
    private const val FRONT_FROM_DEG = 50f
    private const val HITTING_SIDE_PERCENTILE = 0.2
    private const val OTHER_SIDE_PERCENTILE = 0.8
    /** Below this the nose does not tell which side of the player the camera is on. */
    private const val MIN_PROFILE_FORWARD = 0.3f
    private const val MIN_TORSO_LEN = 1e-3f
    /** Fewest usable frames a short stroke window may be read from. */
    private const val MIN_SPARSE_SAMPLES = 3
    private const val RAD_TO_DEG = (180.0 / PI).toFloat()

    fun viewSample(
        keypoints: List<Keypoint2D>,
        aspectRatio: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): ViewSample? {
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

        return ViewSample(
            forward = (nose.x - (le.x + re.x) / 2f) * aspectRatio / NOSE_TO_TORSO_RATIO / torso,
            lateral = (le.x - re.x) * aspectRatio / EARS_TO_TORSO_RATIO / torso,
            chest = (ls.x - rs.x) * aspectRatio / SHOULDERS_TO_TORSO_RATIO / torso
        )
    }

    /** Camera angle over [samples]; null when there are none. */
    fun angleDeg(samples: List<ViewSample>, handedness: Handedness): Float? {
        if (samples.isEmpty()) return null
        val forward = median(samples.map { it.forward })
        val lateral = median(samples.map { it.lateral })
        // Right-hander looking towards +x shows the camera the right (hitting) side.
        val otherSide = abs(forward) >= MIN_PROFILE_FORWARD && (forward > 0) != (handedness == Handedness.RIGHT)
        val chest = percentile(
            samples.map { it.chest },
            if (otherSide) OTHER_SIDE_PERCENTILE else HITTING_SIDE_PERCENTILE
        )
        val chestDeg = asin(chest.coerceIn(-1f, 1f)) * RAD_TO_DEG
        if (chestDeg <= SIDE_UP_TO_DEG || (forward == 0f && lateral == 0f)) return chestDeg
        val headDeg = 90f - atan2(abs(forward), lateral) * RAD_TO_DEG - ZERO_OFFSET_DEG
        return maxOf(chestDeg, headDeg)
    }

    /**
     * Angle over the frames from [lookbackMs] before the stroke to the stroke end. Null with fewer
     * usable frames than two thirds of the window (rounded up, at least 3), capped at [minSamples].
     */
    fun estimateForStroke(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        aspectRatio: Float,
        handedness: Handedness,
        lookbackMs: Long = 1000L,
        minSamples: Int = 6
    ): Float? {
        val from = frames[stroke.startFrame].timestampMs - lookbackMs
        val until = frames[stroke.endFrame].timestampMs
        val window = frames.filter { it.timestampMs in from..until }
        val samples = window.mapNotNull { viewSample(it.keypoints, aspectRatio) }
        // A slow pose model gives few frames per stroke, so a missed detection or two is tolerated.
        val needed = minOf(minSamples, maxOf(MIN_SPARSE_SAMPLES, (2 * window.size + 2) / 3))
        return if (samples.size < needed) null else angleDeg(samples, handedness)
    }

    fun classify(angleDeg: Float): CameraView = when {
        angleDeg < BEHIND_BELOW_DEG -> CameraView.BEHIND
        angleDeg < SIDE_UP_TO_DEG -> CameraView.SIDE
        angleDeg < FRONT_FROM_DEG -> CameraView.FRONT_45
        else -> CameraView.FRONT
    }

    /**
     * True when [angleDeg] is inside the bounds of [view], widened by [slackDeg] at the 50 deg
     * bound and by half of it at the narrow -10 and 10 deg bounds.
     */
    fun isConsistent(angleDeg: Float, view: CameraView, slackDeg: Float = 10f): Boolean {
        val narrow = slackDeg / 2f
        val (low, high) = when (view) {
            CameraView.BEHIND -> Float.NEGATIVE_INFINITY to BEHIND_BELOW_DEG + narrow
            CameraView.SIDE -> BEHIND_BELOW_DEG - narrow to SIDE_UP_TO_DEG + narrow
            CameraView.FRONT_45 -> SIDE_UP_TO_DEG - narrow to FRONT_FROM_DEG + slackDeg
            CameraView.FRONT -> FRONT_FROM_DEG - slackDeg to Float.POSITIVE_INFINITY
        }
        return angleDeg >= low && angleDeg <= high
    }

    private fun median(values: List<Float>): Float = percentile(values, 0.5)

    /** Linear interpolation between order statistics (numpy.percentile default). */
    private fun percentile(values: List<Float>, p: Double): Float {
        val sorted = values.sorted()
        val position = (sorted.size - 1) * p
        val low = position.toInt()
        val high = minOf(low + 1, sorted.size - 1)
        return sorted[low] + (position - low).toFloat() * (sorted[high] - sorted[low])
    }
}
