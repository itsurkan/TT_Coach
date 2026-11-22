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

    // ---- finishFrame / contactFrame ----

    /** Wrist-only frames. x built from [steps] (index -> delta at that frame); timestamps via [ts]. */
    private fun wristFrames(
        n: Int,
        ts: (Int) -> Long,
        steps: Map<Int, Float> = emptyMap(),
        y: (Int) -> Float = { 0.9f },
        score: (Int) -> Float = { 0.9f }
    ): List<PoseFrame2D> {
        var x = 0.3f
        return (0 until n).map { i ->
            x += steps[i] ?: 0f
            val kps = MutableList(17) { Keypoint2D(0.5f, 0.5f, 0.9f) }
            kps[10] = Keypoint2D(x, y(i), score(i))
            PoseFrame2D(i, ts(i), kps)
        }
    }

    /** Triple of steps centred on [c] (a, 2a, a): the smoothed speed argmax is exactly [c]. */
    private fun bump(c: Int, a: Float) = mapOf(c - 1 to a, c to 2 * a, c + 1 to a)

    private val finStroke = Stroke2D(0, startFrame = 0, peakFrame = 2, endFrame = 12, peakSpeed = 1f)

    @Test fun contactIsSmoothedSpeedArgmaxAfterPeakAt17And34Ms() {
        for (dt in listOf(17L, 34L)) {
            val frames = wristFrames(14, ts = { it * dt }, steps = bump(4, 0.02f))
            assertEquals(4, StrokeKeyFrames.contactFrame(finStroke, frames, Handedness.RIGHT, 1f, 0.3f), "dt=$dt")
        }
    }

    @Test fun contactSearchStopsAt250MsAfterPeak() {
        // bump A at +2 frames (small), bump B much later and bigger: B is beyond peak+250ms.
        for (dt in listOf(17L, 34L)) {
            val far = 2 + (400L / dt).toInt()
            val steps = bump(4, 0.01f) + bump(far, 0.05f)
            val stroke = finStroke.copy(endFrame = far + 3)
            val frames = wristFrames(far + 5, ts = { it * dt }, steps = steps)
            assertEquals(4, StrokeKeyFrames.contactFrame(stroke, frames, Handedness.RIGHT, 1f, 0.3f), "dt=$dt")
        }
    }

    @Test fun contactUsesRealTimestampsNotFrameIndex() {
        // Non-uniform: frames after 5 are spaced 34ms instead of 17ms; +250ms from peak (frame 2, t=34)
        // is t=284 -> nearest frame 11 (t=17*5+34*6=289), far beyond index-based 250/17=15 frames? No:
        // bump B at frame 13 (t=357) > 284 so it must be ignored even though 13 < 2+15.
        val ts = { i: Int -> if (i <= 5) i * 17L else 85L + (i - 5) * 34L }
        val steps = bump(4, 0.01f) + bump(13, 0.05f)
        val stroke = finStroke.copy(endFrame = 16)
        val frames = wristFrames(18, ts = ts, steps = steps)
        assertEquals(4, StrokeKeyFrames.contactFrame(stroke, frames, Handedness.RIGHT, 1f, 0.3f))
    }

    @Test fun finishIsHighestWristAfterContactIgnoringEarlierMinimum() {
        for (dt in listOf(17L, 34L)) {
            val y = { i: Int -> when (i) { 1 -> 0.1f; 6 -> 0.4f; in 7..13 -> 0.7f; else -> 0.6f } }
            val frames = wristFrames(14, ts = { it * dt }, steps = bump(4, 0.02f), y = y)
            assertEquals(6, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 1f, 0.3f), "dt=$dt")
        }
    }

    @Test fun finishSkipsLowScoreWristFrames() {
        val y = { i: Int -> when (i) { 6 -> 0.4f; 7 -> 0.45f; in 8..13 -> 0.7f; else -> 0.6f } }
        val frames = wristFrames(14, ts = { it * 17L }, steps = bump(4, 0.02f), y = y,
            score = { if (it == 6) 0.1f else 0.9f })
        assertEquals(7, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 1f, 0.3f))
    }

    @Test fun finishFallsBackToContactWhenNoFrameQualifies() {
        val frames = wristFrames(14, ts = { it * 17L }, steps = bump(4, 0.02f), score = { if (it >= 2) 0.1f else 0.9f })
        val contact = StrokeKeyFrames.contactFrame(finStroke, frames, Handedness.RIGHT, 1f, 0.3f)
        assertEquals(2, contact)
        assertEquals(contact, StrokeKeyFrames.finishFrame(finStroke, frames, Handedness.RIGHT, 1f, 0.3f))
    }

    @Test fun finishEndIsCappedAtLastIndex() {
        val y = { i: Int -> if (i == 13) 0.2f else 0.7f }
        val frames = wristFrames(14, ts = { it * 17L }, steps = bump(4, 0.02f), y = y)
        val stroke = finStroke.copy(endFrame = 100)
        assertEquals(13, StrokeKeyFrames.finishFrame(stroke, frames, Handedness.RIGHT, 1f, 0.3f))
    }
}
