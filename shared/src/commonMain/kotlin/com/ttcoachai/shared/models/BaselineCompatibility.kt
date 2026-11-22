package com.ttcoachai.shared.models

import com.ttcoachai.shared.drill.DrillMetrics

/**
 * Whether a stored personal baseline was derived with key-frame metric sampling.
 * Baselines calibrated before that change hold knee/torso/shoulder/follow-through stats from the old
 * sampling frames and lack `elbow_windup`; using them would cue against mismatched numbers, so the
 * personal-baseline path treats them as absent and re-gates calibration. Standard mode is unaffected.
 */
object BaselineCompatibility {
    fun usesKeyFrameMetrics(baseline: PersonalBaseline): Boolean =
        DrillMetrics.METRIC_ELBOW_WINDUP in baseline.metricStats
}
