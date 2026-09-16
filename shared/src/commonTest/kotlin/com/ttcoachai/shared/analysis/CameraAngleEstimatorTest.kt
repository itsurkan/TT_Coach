package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CameraAngleEstimatorTest {

    /** Torso: shoulder-mid (0.5, 0.3), hip-mid (0.5, 0.6) → torsoLen 0.3. */
    private fun frameWithShoulderSep(sepX: Float, score: Float = 1f): PoseFrame2D {
        val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
        kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.5f - sepX / 2, 0.3f, score)
        kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.5f + sepX / 2, 0.3f, score)
        kp[Coco17.LEFT_HIP] = Keypoint2D(0.5f, 0.6f, 1f)
        kp[Coco17.RIGHT_HIP] = Keypoint2D(0.5f, 0.6f, 1f)
        return PoseFrame2D(0, 0L, kp)
    }

    @Test
    fun perfectProfileIsZeroYaw() {
        val frames = List(10) { frameWithShoulderSep(0f) }
        assertEquals(0f, CameraAngleEstimator.estimateSideViewYawDeg(frames, 1f)!!, 0.5f)
    }

    @Test
    fun thirtyDegreeYawFromForeshortening() {
        // sin(30°) = sep / (0.9 × 0.3) → sep = 0.5 × 0.27 = 0.135
        val sep = (sin(30.0 * PI / 180.0) * 0.9 * 0.3).toFloat()
        val frames = List(10) { frameWithShoulderSep(sep) }
        assertEquals(30f, CameraAngleEstimator.estimateSideViewYawDeg(frames, 1f)!!, 1.5f)
    }

    @Test
    fun lowPercentileIgnoresGlitchFrames() {
        // A single glitch frame with a wildly wrong yaw shouldn't move p20 off the
        // dominant profile reading — same robustness the old median gave against
        // outliers, now via the low-percentile aggregation.
        val frames = List(9) { frameWithShoulderSep(0f) } + frameWithShoulderSep(0.25f)
        assertEquals(0f, CameraAngleEstimator.estimateSideViewYawDeg(frames, 1f)!!, 0.5f)
    }

    @Test
    fun lowConfidenceShouldersYieldNull() {
        val frames = List(10) { frameWithShoulderSep(0.1f, score = 0.1f) }
        assertNull(CameraAngleEstimator.estimateSideViewYawDeg(frames, 1f))
    }

    @Test
    fun emptyInputYieldsNull() {
        assertNull(CameraAngleEstimator.estimateSideViewYawDeg(emptyList(), 1f))
    }

    @Test
    fun perStrokeYawCombinesLookbackAndStrokeWindow() {
        // Profile frames 0..9 (sep 0); swing frames 10..15 with the torso visibly
        // rotated (sep 0.2 — the player's OWN rotation, not the camera). At
        // intervalMs=100 the 1000 ms lookback covers frames 0..9, and the combined
        // window is lookback + stroke (0..15) — the low end of that combined
        // distribution is still the profile reading from the lookback.
        val frames = List(10) { frameWithShoulderSep(0f) } + List(6) { frameWithShoulderSep(0.2f) }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 10, peakFrame = 13, endFrame = 15, peakSpeed = 2f)
        assertEquals(0f, CameraAngleEstimator.estimateYawForStroke(frames, stroke, 1f, 100L)!!, 0.5f)
    }

    @Test
    fun perStrokeYawAtRecordingStartEstimatesFromStrokeWindowAlone() {
        // Stroke begins at frame 0 → no lookback frames exist → the window is just
        // the stroke itself.
        val sep = (sin(30.0 * PI / 180.0) * 0.9 * 0.3).toFloat()
        val frames = List(6) { frameWithShoulderSep(sep) }
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 0, peakFrame = 3, endFrame = 5, peakSpeed = 2f)
        assertEquals(30f, CameraAngleEstimator.estimateYawForStroke(frames, stroke, 1f, 100L)!!, 1.5f)
    }

    @Test
    fun continuousPlayLookbackDominatedByPreviousSwingStillAcceptsSideCamera() {
        // Continuous-play footage: the lookback window is almost entirely the
        // PREVIOUS stroke's follow-through/recovery with the torso rotated away
        // from profile (sep 0.2), except the ~25% of frames where the body sweeps
        // back through near-profile during that cycle (sep 0). A genuinely side-on
        // camera should still be accepted (estimate ≈ 0°) because the low end of
        // the distribution reflects the camera, not the player's rotation.
        val lookback = List(5) { frameWithShoulderSep(0f) } + List(15) { frameWithShoulderSep(0.2f) }
        val strokeFrames = List(1) { frameWithShoulderSep(0.2f) }
        val frames = lookback + strokeFrames
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 20, peakFrame = 20, endFrame = 20, peakSpeed = 2f)
        assertEquals(0f, CameraAngleEstimator.estimateYawForStroke(frames, stroke, 1f, 100L, lookbackMs = 2000L)!!, 0.5f)
    }

    @Test
    fun frontishCameraNeverReachesProfileAndStaysRejected() {
        // A front-ish camera never sees the shoulders overlap: apparent yaw stays
        // high (60°) on every frame, so even the low percentile stays high and a
        // 30° placement gate would still reject it.
        val sep = (sin(60.0 * PI / 180.0) * 0.9 * 0.3).toFloat()
        val frames = List(10) { frameWithShoulderSep(sep) }
        assertEquals(60f, CameraAngleEstimator.estimateSideViewYawDeg(frames, 1f)!!, 1.5f)
    }

    @Test
    fun sideCameraReachesProfileOnlyDuringStrokeIsStillAccepted() {
        // Static open ready stance (sep for 40°) throughout the lookback — the body
        // only sweeps through profile (sep 0) during the stroke itself, for >=20%
        // of the combined lookback+stroke window. The estimator must look at the
        // combined window (not the lookback alone) to catch this side camera.
        val lookback = List(10) { frameWithShoulderSep((sin(40.0 * PI / 180.0) * 0.9 * 0.3).toFloat()) }
        val strokeFrames = List(3) { frameWithShoulderSep(0f) }
        val frames = lookback + strokeFrames
        val stroke = Stroke2D(strokeIndex = 0, startFrame = 10, peakFrame = 11, endFrame = 12, peakSpeed = 2f)
        assertEquals(0f, CameraAngleEstimator.estimateYawForStroke(frames, stroke, 1f, 100L)!!, 0.5f)
    }
}
