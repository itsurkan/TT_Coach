package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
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

    /**
     * Finish: the frame with the minimum wrist y (highest wrist; image y grows downward) in
     * `[peakFrame .. min(endFrame, lastIndex)]`, low-score wrist frames skipped; falls back to the
     * peak frame when none qualifies. Frames before the peak are never considered.
     *
     * The search does not start at the fastest wrist frame after the peak (a contact proxy): when the
     * arm drops back fast, that frame is already in the recovery.
     */
    fun finishFrame(stroke: Stroke2D, frames: List<PoseFrame2D>, handedness: Handedness, minScore: Float): Int {
        val peak = stroke.peakFrame.coerceIn(0, frames.lastIndex)
        val wristIdx = Coco17.wrist(handedness)
        var best = peak
        var bestY = Float.POSITIVE_INFINITY
        for (i in peak..stroke.endFrame.coerceAtMost(frames.lastIndex)) {
            val w = frames[i].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: continue
            if (w.y < bestY) { bestY = w.y; best = i }
        }
        return best
    }
}
