package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot

/**
 * Estimates a LOWER BOUND on camera yaw from 2D shoulder foreshortening: in a true
 * profile the shoulders overlap horizontally; the wider they appear relative to
 * torso length, the further the camera is from perpendicular. KMP port of the
 * camera-yaw compensation idea in poses_viewer's MannequinEditor — the z-based math
 * there (extractTorsoLegs.ts) needs MediaPipe z and cannot work on COCO-17.
 *
 * The estimator cannot separate camera placement from the player's own axial body
 * rotation: a player's torso sweeps through profile relative to the camera once per
 * stroke cycle regardless of where the camera stands, so per-frame apparent yaw
 * swings widely even under a fixed camera. What differs between a true side camera
 * and a front-ish one is the LOW end of that per-frame distribution — a side camera
 * lets the body reach (near-)profile at some point in the cycle (low apparent yaw),
 * while a front-ish camera never does (apparent yaw stays high even at its lowest).
 * We therefore aggregate with the 20th percentile ([YAW_PERCENTILE]) over the full
 * window rather than the median or the minimum: the median tracks the player's
 * rotation (confounded), the minimum is fragile to single-frame tracking glitches,
 * and a low-but-not-lowest percentile is close to the true placement while staying
 * robust to a few bad frames.
 *
 * The window covers a full stroke cycle — the [DEFAULT_LOOKBACK_MS] before the
 * stroke plus the stroke itself ([estimateYawForStroke]) — because a single cycle
 * is what gives the body its chance to pass through profile. The Phase 3 live loop
 * wraps [estimateSideViewYawDeg] in a rolling ~1 s window the same way.
 *
 * Returns |yaw| only — foreshortening cannot recover the sign, and the 1/cos
 * correction (ViewGeometry.xScale) is sign-independent anyway.
 *
 * NOTE: takes the raw aspectRatio (NOT xScale) — this runs BEFORE any yaw is known.
 *
 * Residual limitation (DESIGN_LIMITATIONS L-25): this is a placement gate, not a
 * true yaw measurement — it bounds camera yaw from below-ish (accepts side-ish
 * views, rejects front-ish views) rather than pretending to measure the camera's
 * actual angle. Because p20 sits above the true camera yaw whenever the body
 * doesn't reach exact profile within the window, the resulting `ViewGeometry.xScale`
 * correction is correspondingly mild. Needs protocol-footage validation.
 *
 * Limitation: forward lean at intermediate yaw overestimates yaw slightly (≤2° for
 * ready-stance lean ≤20°); negligible for the 30° gate.
 */
object CameraAngleEstimator {

    /**
     * Biacromial width ≈ 0.259·H, shoulder–hip torso length ≈ 0.288·H
     * (Drillis & Contini 1966 — same source as poses_viewer bone lengths)
     * → shoulder width ≈ 0.9 × torso length.
     */
    const val SHOULDER_TO_TORSO_RATIO = 0.9f

    /**
     * Percentile (nearest-rank) used to aggregate per-frame yaw over a window — see
     * the class KDoc for why the low end of the distribution tracks camera
     * placement while the median tracks the player's own body rotation.
     */
    const val YAW_PERCENTILE = 0.2f

    /** Pre-stroke ready-stance window in ms — fps-independent (DESIGN_LIMITATIONS L-02). */
    const val DEFAULT_LOOKBACK_MS = 1000L

    private const val RAD_TO_DEG = (180.0 / PI).toFloat()
    private const val MIN_TORSO_LEN = 1e-4f

    /**
     * Per-rep yaw: estimated over ONE window spanning the [lookbackMs] before the
     * stroke through the end of the stroke itself — a full cycle gives the body its
     * chance to pass through profile, whichever part of the cycle that happens in.
     * (Estimating from the stroke alone, or the lookback alone, would each miss the
     * profile pass on footage where continuous strokes chain — see class KDoc.)
     */
    fun estimateYawForStroke(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        aspectRatio: Float,
        intervalMs: Long,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        lookbackMs: Long = DEFAULT_LOOKBACK_MS
    ): Float? {
        require(intervalMs > 0) { "intervalMs must be > 0, got $intervalMs" }
        val lookbackFrames = (lookbackMs / intervalMs).toInt().coerceAtLeast(1)
        val from = (stroke.startFrame - lookbackFrames).coerceAtLeast(0)
        val until = (stroke.endFrame + 1).coerceIn(0, frames.size)
        if (from >= until) return null
        return estimateSideViewYawDeg(frames.subList(from, until), aspectRatio, minScore)
    }

    /** p20 per-frame yaw over every frame in the window with a person. Null if none qualify. */
    fun estimateSideViewYawDeg(
        frames: List<PoseFrame2D>,
        aspectRatio: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): Float? {
        val perFrame = frames.asSequence()
            .filter { it.keypoints.isNotEmpty() }
            .mapNotNull { frameYawDeg(it.keypoints, aspectRatio, minScore) }
            .toList()
        if (perFrame.isEmpty()) return null
        return percentile(perFrame, YAW_PERCENTILE)
    }

    internal fun frameYawDeg(kp: List<Keypoint2D>, aspectRatio: Float, minScore: Float): Float? {
        val ls = kp.getOrNull(Coco17.LEFT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        val rs = kp.getOrNull(Coco17.RIGHT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        val lh = kp.getOrNull(Coco17.LEFT_HIP)?.takeIf { it.score >= minScore } ?: return null
        val rh = kp.getOrNull(Coco17.RIGHT_HIP)?.takeIf { it.score >= minScore } ?: return null

        val torsoLen = hypot(
            ((ls.x + rs.x) / 2f - (lh.x + rh.x) / 2f) * aspectRatio,
            (ls.y + rs.y) / 2f - (lh.y + rh.y) / 2f
        )
        if (torsoLen < MIN_TORSO_LEN) return null

        val shoulderSepX = abs(rs.x - ls.x) * aspectRatio
        val sinYaw = (shoulderSepX / (SHOULDER_TO_TORSO_RATIO * torsoLen)).coerceIn(0f, 1f)
        return asin(sinYaw) * RAD_TO_DEG
    }

    /** Nearest-rank percentile: index = ceil(p × n) − 1, clamped into range. */
    internal fun percentile(values: List<Float>, p: Float): Float {
        val sorted = values.sorted()
        val rank = kotlin.math.ceil(p * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }
}
