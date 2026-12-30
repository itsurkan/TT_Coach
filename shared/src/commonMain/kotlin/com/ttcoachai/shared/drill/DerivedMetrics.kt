package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.ShoulderTurn
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D

/**
 * Computes the two DERIVED metric keys ([DrillMetrics.DERIVED_KEYS]) for one stroke — the metrics
 * that are NOT key-frame angles ([KeyFrameMetrics]): stroke speed (the detector's peak wrist speed), and the shoulder turn (an
 * approximate, side-view-only value). ONE function feeds all three call sites (live rep processor, calibrator, batch
 * analyzer) so the derived metrics are identical across paths by construction.
 *
 * Keys are OMITTED (not zero/NaN) when a metric can't be computed for this stroke (gated keypoints,
 * degenerate torso) — same contract as peak metrics.
 */
object DerivedMetrics {

    fun merge(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): Map<String, Double> {
        val out = mutableMapOf<String, Double>()

        // stroke speed — always present
        out[DrillMetrics.METRIC_STROKE_SPEED] = stroke.peakSpeed.toDouble()

        // shoulder turn (backswing → finish); omitted when unmeasurable
        ShoulderTurn.compute(frames, stroke, handedness, xScale, minScore)
            ?.let { out[DrillMetrics.METRIC_SHOULDER_TURN] = it }

        return out
    }
}
