package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.test.Test
import kotlin.test.assertEquals

class StrokeKeyFramesTest {
    private fun frame(i: Int, wx: Float, score: Float = 0.9f): PoseFrame2D {
        val kps = MutableList(17) { Keypoint2D(0.5f, 0.5f, 0.9f) }
        kps[10] = Keypoint2D(wx, 0.5f, score) // right wrist
        return PoseFrame2D(frameIndex = i, timestampMs = i * 50L, keypoints = kps)
    }

    // x: rest .6, back to .4 (frame 3 apex), then forward to .7 at peak (frame 6)
    private val xs = listOf(0.60f, 0.55f, 0.45f, 0.40f, 0.45f, 0.58f, 0.70f, 0.66f, 0.62f)
    private val stroke = Stroke2D(0, startFrame = 0, peakFrame = 6, endFrame = 8, peakSpeed = 1f)

    @Test fun picksFrameFarthestBehindAlongStrokeDirection() {
        val frames = xs.mapIndexed { i, x -> frame(i, x) }
        assertEquals(3, StrokeKeyFrames.windupFrame(stroke, frames, Handedness.RIGHT, 0.3f))
    }

    @Test fun mirroredStrokeDirectionPicksMaxX() {
        val frames = xs.mapIndexed { i, x -> frame(i, 1f - x) }
        assertEquals(3, StrokeKeyFrames.windupFrame(stroke, frames, Handedness.RIGHT, 0.3f))
    }

    @Test fun skipsLowScoreFrames() {
        val x2 = xs.toMutableList().also { it[4] = 0.46f }
        val frames = x2.mapIndexed { i, x -> frame(i, x, if (i == 3) 0.1f else 0.9f) }
        assertEquals(2, StrokeKeyFrames.windupFrame(stroke, frames, Handedness.RIGHT, 0.3f))
    }

    @Test fun fallsBackToStartWhenNothingQualifies() {
        val frames = xs.mapIndexed { i, x -> frame(i, x, 0.1f) }
        assertEquals(0, StrokeKeyFrames.windupFrame(stroke, frames, Handedness.RIGHT, 0.3f))
    }

    // ---- finishFrame ----

    /** Wrist-only frames with the given wrist [y] and [score] per frame; timestamps via [ts]. */
    private fun wristFrames(
        n: Int,
        ts: (Int) -> Long,
        y: (Int) -> Float,
        score: (Int) -> Float = { 0.9f }
    ): List<PoseFrame2D> = (0 until n).map { i ->
        val kps = MutableList(17) { Keypoint2D(0.5f, 0.5f, 0.9f) }
        kps[10] = Keypoint2D(0.3f, y(i), score(i))
        PoseFrame2D(i, ts(i), kps)
    }

    private val finStroke = Stroke2D(0, startFrame = 0, peakFrame = 2, endFrame = 12, peakSpeed = 1f)

    @Test fun fastRecoveryAfterTheApexDoesNotMoveTheFinish() {
        // Slow rise from the peak (frame 2) to the apex (frame 5), then a drop much faster than the rise.
        val ys = listOf(0.60f, 0.60f, 0.60f, 0.55f, 0.50f, 0.45f, 0.65f, 0.85f, 0.95f, 0.95f, 0.95f, 0.95f, 0.95f)
        for (dt in listOf(17L, 34L)) {
            val frames = wristFrames(ys.size, ts = { it * dt }, y = { ys[it] })
            assertEquals(5, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 0.3f), "dt=$dt")
        }
    }

    @Test fun finishIsHighestWristAfterThePeakIgnoringEarlierMinimum() {
        for (dt in listOf(17L, 34L)) {
            val y = { i: Int -> when (i) { 1 -> 0.1f; 6 -> 0.4f; in 7..13 -> 0.7f; else -> 0.6f } }
            val frames = wristFrames(14, ts = { it * dt }, y = y)
            assertEquals(6, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 0.3f), "dt=$dt")
        }
    }

    @Test fun finishSkipsLowScoreWristFrames() {
        val y = { i: Int -> when (i) { 6 -> 0.4f; 7 -> 0.45f; in 8..13 -> 0.7f; else -> 0.6f } }
        val frames = wristFrames(14, ts = { it * 17L }, y = y, score = { if (it == 6) 0.1f else 0.9f })
        assertEquals(7, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 0.3f))
    }

    @Test fun finishFallsBackToThePeakWhenNoFrameQualifies() {
        val frames = wristFrames(14, ts = { it * 17L }, y = { 0.6f }, score = { if (it >= 2) 0.1f else 0.9f })
        assertEquals(2, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 0.3f))
    }

    @Test fun finishEndIsCappedAtLastIndex() {
        val frames = wristFrames(14, ts = { it * 17L }, y = { if (it == 13) 0.2f else 0.7f })
        val stroke = finStroke.copy(endFrame = 100)
        assertEquals(13, StrokeKeyFrames.finishFrame(stroke, frames, Handedness.RIGHT, 0.3f))
    }
}
