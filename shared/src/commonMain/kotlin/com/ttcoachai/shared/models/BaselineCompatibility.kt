package com.ttcoachai.shared.models

import com.ttcoachai.shared.drill.DrillMetrics

/**
 * Whether a stored personal baseline was derived with key-frame metric sampling.
 * Pre-key-frame baselines always carried the legacy `elbow_angle` stat (peak-sampled); every calibration path
 * now goes through `StrokeMetrics.compute` (KEYFRAME_KEYS + DERIVED_KEYS), which never emits `elbow_angle`, so a
 * baseline is usable iff it does NOT contain that key. This stays true even when a calibration keeps no
 * `elbow_windup` stat (all kept reps null on it). Such old baselines would cue against mismatched
 * numbers, so the personal-baseline path treats them as absent and re-gates calibration. Standard mode is unaffected.
 */
object BaselineCompatibility {
    fun usesKeyFrameMetrics(baseline: PersonalBaseline): Boolean =
        DrillMetrics.METRIC_ELBOW_ANGLE !in baseline.metricStats
}
