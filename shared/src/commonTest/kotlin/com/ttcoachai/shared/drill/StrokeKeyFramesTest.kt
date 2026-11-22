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
}
