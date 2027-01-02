package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule

/**
 * Gates which [DrillMetrics] keys are allowed to cue, based on the FOCUS chips (arm/
 * shoulders/legs/core/hips) the player picked in the exercise editor ([CustomDrillEntity]'s
 * `focusCsv`, `app/.../models/CustomDrillEntity.kt`). Without this gate a drill focused on
 * "arm" still cued on `knee_bend` (legs) — the live training path (`TrainingActivity`)
 * built `rules`/`metricBands` from every metric with a rule or band, ignoring the focus chips
 * entirely.
 *
 * Empty focus keys means "no restriction" — [filterBands]/[filterRules] pass the input through
 * unchanged. This is load-bearing: the seeded drills (`ShippedBaselines`-backed
 * "custom_seed_forehand_andrii"/"custom_seed_forehand_general") have empty `focusCsv` and must
 * keep cueing on every configured metric.
 */
object DrillFocus {

    const val ARM = "arm"
    const val SHOULDERS = "shoulders"
    const val LEGS = "legs"
    const val CORE = "core"
    const val HIPS = "hips"

    /** Canonical ordering, mirrors `app/.../ui/ExerciseEditorLogic.kt`'s FOCUS_ORDER. */
    val ORDER: List<String> = listOf(ARM, SHOULDERS, LEGS, CORE, HIPS)

    /** Focus key -> the [DrillMetrics] metric keys it unlocks. */
    val METRICS_BY_FOCUS: Map<String, List<String>> = mapOf(
        ARM to listOf(
            DrillMetrics.METRIC_ELBOW_WINDUP,
            DrillMetrics.METRIC_ELBOW_WORK,
            DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D,
            DrillMetrics.METRIC_STROKE_SPEED
        ),
        SHOULDERS to listOf(DrillMetrics.METRIC_SHOULDER_ANGLE),
        LEGS to listOf(DrillMetrics.METRIC_KNEE_BEND),
        CORE to listOf(DrillMetrics.METRIC_TORSO_LEAN, DrillMetrics.METRIC_SHOULDER_TURN),
        HIPS to listOf(DrillMetrics.METRIC_SHOULDER_TURN)
    )

    /** Split a CSV of focus keys, trimming whitespace, dropping blanks and unrecognized keys. */
    fun parseCsv(csv: String): Set<String> =
        csv.split(",").map { it.trim() }.filter { it.isNotEmpty() && it in ORDER }.toSet()

    /** Union of the metric keys unlocked by [focusKeys]; unknown keys are ignored. */
    fun metricKeysFor(focusKeys: Set<String>): Set<String> =
        focusKeys.flatMap { METRICS_BY_FOCUS[it].orEmpty() }.toSet()

    /**
     * True when [metricKey] may cue under [focusKeys]; empty focus allows everything. The hand
     * heights ([DrillMetrics.HAND_HEIGHT_KEYS]) belong to [ARM].
     */
    fun allows(metricKey: String, focusKeys: Set<String>): Boolean = when {
        focusKeys.isEmpty() -> true
        metricKey in DrillMetrics.HAND_HEIGHT_KEYS -> ARM in focusKeys
        else -> metricKey in metricKeysFor(focusKeys)
    }

    /**
     * [allows], and the drill has a norm for [metricKey]. [normKeys] = metrics with a band or a
     * baseline rule; a metric left blank in the editor stays silent from every camera side. Hand
     * heights have no row of their own, so only the focus decides them.
     */
    fun mayCue(metricKey: String, focusKeys: Set<String>, normKeys: Set<String>): Boolean =
        allows(metricKey, focusKeys) && (metricKey !in DrillMetrics.ALL_KEYS || metricKey in normKeys)

    /**
     * Keeps only the [bands] entries whose key is unlocked by [focusKeys]. Empty [focusKeys]
     * means "no restriction" — [bands] is returned unchanged.
     */
    fun <T> filterBands(bands: Map<String, T>, focusKeys: Set<String>): Map<String, T> {
        if (focusKeys.isEmpty()) return bands
        val allowed = metricKeysFor(focusKeys)
        return bands.filterKeys { it in allowed }
    }

    /**
     * Keeps only the [rules] whose [BaselineRule.metricKey] is a [DrillMetrics] key AND is
     * unlocked by [focusKeys]. Empty [focusKeys] means "no restriction" — [rules] is returned
     * unchanged. A rule whose `metricKey` is NOT a [DrillMetrics] key (e.g. a
     * [BaselineRule.RhythmRule] from `BaselineRuleFactory.defaultRules`, keyed on a phase name
     * like `"rhythm:<phase>"`, not a body-part metric) always passes through untouched — focus
     * chips gate body-part metric cueing only, never rhythm/tempo coaching.
     */
    fun filterRules(rules: List<BaselineRule>, focusKeys: Set<String>): List<BaselineRule> {
        if (focusKeys.isEmpty()) return rules
        val allowed = metricKeysFor(focusKeys)
        return rules.filter { it.metricKey !in DrillMetrics.ALL_KEYS || it.metricKey in allowed }
    }
}
