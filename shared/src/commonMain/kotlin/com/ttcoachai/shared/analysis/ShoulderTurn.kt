package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.drill.StrokeKeyFrames
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin

/**
 * How far the shoulders turn from the deepest backswing to the finish, in approximate degrees.
 * Side view only. From the side the shoulder line points at the camera when square and shows its
 * length when turned; the signed horizontal shoulder distance over the torso length gives the angle.
 * Compare qualitatively: the value is not a measured joint angle and is never shown or spoken.
 */
object ShoulderTurn {

    /** Shoulder width over torso length. An assumption, not a measurement of the player. */
    const val SHOULDER_TO_TORSO = 0.78f

    /** Half-window (ms) of the median smoothing. */
    private const val SMOOTH_RADIUS_MS = 70L
    private const val MIN_FRAMES = 3
    private const val MIN_TORSO_LEN = 0.02f

    /** Null when shoulders or hips are not seen, the torso is degenerate or the backswing has too few frames. */
    fun compute(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): Double? {
        val end = minOf(stroke.endFrame, frames.lastIndex)
        val torso = SignalMath.medianTorsoLength(frames.subList(stroke.startFrame, end + 1), xScale, minScore)
        if (torso == null || torso < MIN_TORSO_LEN) return null

        val backswing = (stroke.startFrame..minOf(stroke.peakFrame, frames.lastIndex))
            .filter { shoulderDx(frames[it], xScale, minScore) != null }
        if (backswing.size < MIN_FRAMES) return null

        val finishFrame = StrokeKeyFrames.finishFrame(stroke, frames, handedness, xScale, minScore)
        val finish = angleAt(frames, finishFrame, torso, xScale, minScore) ?: return null
        return backswing
            .mapNotNull { angleAt(frames, it, torso, xScale, minScore) }
            .maxOfOrNull { abs(it - finish) }
    }

    /** Signed angle at [index] in degrees, from the median shoulder distance of the frames around it. */
    private fun angleAt(
        frames: List<PoseFrame2D>,
        index: Int,
        torso: Float,
        xScale: Float,
        minScore: Float
    ): Double? {
        val time = frames[index].timestampMs
        var from = index
        while (from > 0 && time - frames[from - 1].timestampMs <= SMOOTH_RADIUS_MS) from--
        var to = index
        while (to < frames.lastIndex && frames[to + 1].timestampMs - time <= SMOOTH_RADIUS_MS) to++
        val values = (from..to).mapNotNull { shoulderDx(frames[it], xScale, minScore) }
        if (values.isEmpty()) return null
        val ratio = (SignalMath.median(values) / torso / SHOULDER_TO_TORSO).coerceIn(-1f, 1f)
        return asin(ratio.toDouble()) * 180.0 / PI
    }

    private fun shoulderDx(frame: PoseFrame2D, xScale: Float, minScore: Float): Float? {
        val ls = frame.keypoints.getOrNull(Coco17.LEFT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        val rs = frame.keypoints.getOrNull(Coco17.RIGHT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        return (rs.x - ls.x) * xScale
    }
}
