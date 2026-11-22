package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.ShoulderCoil
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D

/**
 * Computes the two DERIVED metric keys ([DrillMetrics.DERIVED_KEYS]) for one stroke — the metrics
 * that are NOT key-frame angles ([KeyFrameMetrics]): stroke speed (the detector's peak wrist speed), and the shoulder-coil ratio (a low-confidence
 * rotation proxy). ONE function feeds all three call sites (live rep processor, calibrator, batch
 * analyzer) so the derived metrics are identical across paths by construction.
 *
 * Keys are OMITTED (not zero/NaN) when a metric can't be computed for this stroke (gated keypoints,
 * degenerate coil width) — same contract as peak metrics.
 */
object DerivedMetrics {

    fun merge(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        intervalMs: Long,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        radiusMs: Long = DrillMetrics.DEFAULT_PEAK_RADIUS_MS
    ): Map<String, Double> {
        val out = mutableMapOf<String, Double>()

        // stroke speed — always present
        out[DrillMetrics.METRIC_STROKE_SPEED] = stroke.peakSpeed.toDouble()

        // shoulder-coil ratio (drive.start → drive.end); omitted when unmeasurable
        ShoulderCoil.coilRatio(frames, stroke.startFrame, stroke.endFrame, xScale, intervalMs, minScore, radiusMs)
            ?.let { out[DrillMetrics.METRIC_COIL_RATIO] = it.toDouble() }

        return out
    }
}
