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
}
