package com.ttcoachai.shared.drill

/**
 * Trust rule (context doc §3): precise degrees ONLY for in-plane metrics;
 * everything else is qualitative-only or silent.
 */
enum class MetricPrecision { PRECISE_DEGREES, QUALITATIVE }

object MetricPrecisionPolicy {

    /**
     * Trust rule (context doc §3): precise degrees ONLY for these in-plane angle metrics.
     * Explicitly enumerated — NOT derived from [DrillMetrics.ALL_KEYS], because the derived
     * keys stroke_speed and shoulder_turn are qualitative: shoulder_turn is an estimate (two pose
     * models disagree by 14 degrees on one clip), so it is never a number in text or voice.
     */
    private val preciseKeys = setOf(
        DrillMetrics.METRIC_ELBOW_ANGLE,
        DrillMetrics.METRIC_SHOULDER_ANGLE,
        DrillMetrics.METRIC_KNEE_BEND,
        DrillMetrics.METRIC_TORSO_LEAN,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D,
        DrillMetrics.METRIC_ELBOW_WINDUP,
        DrillMetrics.METRIC_ELBOW_WORK,
    )

    /** Unknown metrics default to QUALITATIVE — never overclaim precision. */
    fun precisionFor(metricKey: String): MetricPrecision =
        if (metricKey in preciseKeys) MetricPrecision.PRECISE_DEGREES else MetricPrecision.QUALITATIVE
}
