package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView

/** A cue needs |value - own norm| > [tolerance] in one of [directions]. */
data class SamePlaceRule(val tolerance: Double, val directions: Set<CueDirection>)

/**
 * Which cues are reliable from a camera side that has no side-view norm, judged against the
 * player's own strokes from the same place ([SamePlaceNorm]).
 */
object ViewCuePolicy {

    private val LOW = setOf(CueDirection.TOO_LOW)
    private val HIGH = setOf(CueDirection.TOO_HIGH)

    private val HAND_HEIGHT_RULES = mapOf(
        DrillMetrics.METRIC_FINISH_HEIGHT to SamePlaceRule(0.20, LOW),
        DrillMetrics.METRIC_START_HEIGHT to SamePlaceRule(0.25, HIGH)
    )

    private val FRONT_45_RULES = HAND_HEIGHT_RULES + mapOf(
        DrillMetrics.METRIC_TORSO_LEAN to SamePlaceRule(12.0, LOW + HIGH),
        DrillMetrics.METRIC_ELBOW_WINDUP to SamePlaceRule(24.0, LOW)
    )

    /** Empty for SIDE (the drill's own norm applies) and BEHIND (no feedback). */
    fun samePlaceRules(view: CameraView): Map<String, SamePlaceRule> = when (view) {
        CameraView.FRONT_45 -> FRONT_45_RULES
        CameraView.FRONT -> HAND_HEIGHT_RULES
        CameraView.SIDE, CameraView.BEHIND -> emptyMap()
    }

    /** Whether a drill that may cue the keys accepted by [allowed] can say anything from [view]. */
    fun hasCues(view: CameraView, allowed: (String) -> Boolean): Boolean = when (view) {
        CameraView.SIDE -> true
        CameraView.BEHIND -> false
        CameraView.FRONT_45, CameraView.FRONT -> samePlaceRules(view).keys.any(allowed)
    }
}
