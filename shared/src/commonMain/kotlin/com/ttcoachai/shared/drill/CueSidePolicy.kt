package com.ttcoachai.shared.drill

/**
 * Single source of truth for one-sided cueing: metrics where only the LOW side is a fault
 * (an elbow that is "too open" in the backswing, "too much work" or "too much shoulder turn" is not coachable). Read by
 * [DrillFeedbackEngine.evaluateRep], the only place a deviation becomes a cue.
 */
object CueSidePolicy {
    val LOWER_ONLY: Set<String> = setOf(
        DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK, DrillMetrics.METRIC_SHOULDER_TURN
    )

    fun allows(metricKey: String, direction: CueDirection): Boolean =
        !(metricKey in LOWER_ONLY && direction == CueDirection.TOO_HIGH)
}
