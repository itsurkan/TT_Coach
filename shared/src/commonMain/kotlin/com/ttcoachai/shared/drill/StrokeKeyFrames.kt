package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/** Key-frame selection inside a detected stroke, for UI snapshots. Pure, handedness-agnostic. */
object StrokeKeyFrames {

    /**
     * Wind-up (backswing apex): the frame in `[stroke.startFrame..stroke.peakFrame]` where the
     * hitting wrist is farthest BEHIND along the stroke's own forward direction (the sign of the
     * wrist's dx into the peak, as in [ForwardStrokeFilter.strokeDx]). Frames whose wrist score is
     * below [minScore] are skipped. Falls back to `startFrame` when the direction is undefined or
     * no frame qualifies.
     *
     * Why not `startFrame`: consecutive strokes share their valley boundary, so a stroke's start
     * is the previous drive's follow-through/ready pose and looks like its own end pose.
     */
    fun windupFrame(stroke: Stroke2D, frames: List<PoseFrame2D>, handedness: Handedness, minScore: Float): Int {
        val dx = ForwardStrokeFilter.strokeDx(stroke, frames, handedness, minScore) ?: return stroke.startFrame
        val dir = sign(dx)
        if (dir == 0f) return stroke.startFrame
        val wristIdx = Coco17.wrist(handedness)
        var best = stroke.startFrame
        var bestBehind = Float.NEGATIVE_INFINITY
        for (i in stroke.startFrame..minOf(stroke.peakFrame, frames.lastIndex)) {
            val w = frames[i].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: continue
            val behind = -dir * w.x
            if (behind > bestBehind) { bestBehind = behind; best = i }
        }
        return best
    }

    /** Search window after the detector peak for the contact frame, in ms. */
    const val CONTACT_WINDOW_MS = 250L

    /** Raw hitting-wrist speed (x scaled by [xScale]) between frames i-1 and i over REAL timestamps; 0 when gated/degenerate. */
    private fun rawWristSpeed(frames: List<PoseFrame2D>, i: Int, wristIdx: Int, xScale: Float, minScore: Float): Float {
        if (i < 1 || i >= frames.size) return 0f
        val a = frames[i - 1].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: return 0f
        val b = frames[i].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: return 0f
        val dt = (frames[i].timestampMs - frames[i - 1].timestampMs) / 1000f
        if (dt <= 0f) return 0f
        return hypot((b.x - a.x) * xScale, b.y - a.y) / dt
    }

    /**
     * Contact (ball-strike proxy): argmax of the 3-frame-smoothed raw wrist speed in
     * `[peakFrame .. min(endFrame, frame nearest peakTs + 250 ms)]`. Torso normalisation is a
     * constant factor, so it is omitted (argmax-invariant). First maximum wins on ties.
     */
    fun contactFrame(stroke: Stroke2D, frames: List<PoseFrame2D>, handedness: Handedness, xScale: Float, minScore: Float): Int {
        val last = frames.lastIndex
        val peak = stroke.peakFrame.coerceIn(0, last)
        val targetTs = frames[peak].timestampMs + CONTACT_WINDOW_MS
        var nearest = peak
        var bestDiff = Long.MAX_VALUE
        for (i in frames.indices) {
            val d = abs(frames[i].timestampMs - targetTs)
            if (d < bestDiff) { bestDiff = d; nearest = i }
        }
        val hi = maxOf(minOf(stroke.endFrame.coerceAtMost(last), nearest), peak)
        val wristIdx = Coco17.wrist(handedness)
        fun s3(j: Int) = (rawWristSpeed(frames, j - 1, wristIdx, xScale, minScore) +
            rawWristSpeed(frames, j, wristIdx, xScale, minScore) +
            rawWristSpeed(frames, j + 1, wristIdx, xScale, minScore)) / 3f
        var best = peak
        var bestV = Float.NEGATIVE_INFINITY
        for (i in peak..hi) {
            val v = s3(i)
            if (v > bestV) { bestV = v; best = i }
        }
        return best
    }

    /**
     * Finish: the frame with the minimum wrist y (highest wrist; image y grows downward) in
     * `[contact .. min(endFrame, lastIndex)]`, low-score wrist frames skipped; falls back to the
     * contact frame when none qualifies. Frames before contact are never considered.
     */
    fun finishFrame(stroke: Stroke2D, frames: List<PoseFrame2D>, handedness: Handedness, xScale: Float, minScore: Float): Int {
        val contact = contactFrame(stroke, frames, handedness, xScale, minScore)
        val wristIdx = Coco17.wrist(handedness)
        var best = contact
        var bestY = Float.POSITIVE_INFINITY
        for (i in contact..stroke.endFrame.coerceAtMost(frames.lastIndex)) {
            val w = frames[i].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: continue
            if (w.y < bestY) { bestY = w.y; best = i }
        }
        return best
    }
}
