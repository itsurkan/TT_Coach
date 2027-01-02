package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards [DrillFocus]'s gating of live-cue metrics by the exercise editor's FOCUS chips.
 * Empty focus = no restriction (seeded drills rely on this); a non-empty focus set must keep
 * exactly its mapped metrics and drop everything else.
 */
class DrillFocusTest {

    private fun rule(metricKey: String) =
        BaselineRule.ConsistencyRule(id = "r_$metricKey", metricKey = metricKey, kSigma = 2.0)

    private val allBands: Map<String, ClosedRange<Double>> = DrillMetrics.ALL_KEYS.associateWith { 0.0..1.0 }
    private val allRules: List<BaselineRule> = DrillMetrics.ALL_KEYS.map { rule(it) }

    @Test
    fun emptyFocusLeavesBandsUnchanged() {
        assertEquals(allBands, DrillFocus.filterBands(allBands, emptySet()))
    }

    @Test
    fun emptyFocusLeavesRulesUnchanged() {
        assertEquals(allRules, DrillFocus.filterRules(allRules, emptySet()))
    }

    @Test
    fun armOnlyKeepsElbowWindupWorkFollowThroughAndSpeed() {
        val filtered = DrillFocus.filterBands(allBands, setOf(DrillFocus.ARM))
        assertEquals(
            setOf(
                DrillMetrics.METRIC_ELBOW_WINDUP,
                DrillMetrics.METRIC_ELBOW_WORK,
                DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D,
                DrillMetrics.METRIC_STROKE_SPEED
            ),
            filtered.keys
        )
    }

    @Test
    fun armOnlyDropsKneeTorsoShoulderAndShoulderTurn() {
        val filtered = DrillFocus.filterBands(allBands, setOf(DrillFocus.ARM))
        assertTrue(DrillMetrics.METRIC_KNEE_BEND !in filtered.keys)
        assertTrue(DrillMetrics.METRIC_TORSO_LEAN !in filtered.keys)
        assertTrue(DrillMetrics.METRIC_SHOULDER_ANGLE !in filtered.keys)
        assertTrue(DrillMetrics.METRIC_SHOULDER_TURN !in filtered.keys)
    }

    @Test
    fun armOnlyKeepsRhythmRulesRegardlessOfMetricKey() {
        val rules = listOf(
            rule(DrillMetrics.METRIC_KNEE_BEND),
            rule(DrillMetrics.METRIC_ELBOW_ANGLE),
            BaselineRule.RhythmRule(id = "r_rhythm", metricKey = "backswing", maxDurationDeviationPct = 25.0)
        )
        val filtered = DrillFocus.filterRules(rules, setOf(DrillFocus.ARM))
        assertEquals(
            listOf(DrillMetrics.METRIC_ELBOW_ANGLE, "backswing"),
            filtered.map { it.metricKey }
        )
    }

    @Test
    fun legsOnlyKeepsOnlyKneeBend() {
        val filteredBands = DrillFocus.filterBands(allBands, setOf(DrillFocus.LEGS))
        assertEquals(setOf(DrillMetrics.METRIC_KNEE_BEND), filteredBands.keys)

        val filteredRules = DrillFocus.filterRules(allRules, setOf(DrillFocus.LEGS))
        assertEquals(listOf(DrillMetrics.METRIC_KNEE_BEND), filteredRules.map { it.metricKey })
    }

    @Test
    fun parseCsvTrimsAndDropsBlanksAndUnknownKeys() {
        assertEquals(
            setOf(DrillFocus.ARM, DrillFocus.LEGS),
            DrillFocus.parseCsv(" arm , , legs,bogus_key")
        )
    }

    @Test
    fun parseCsvOfEmptyStringIsEmptySet() {
        assertEquals(emptySet(), DrillFocus.parseCsv(""))
    }

    @Test
    fun everyMetricInAllKeysIsReachableFromSomeFocusKey() {
        val reachable = DrillFocus.metricKeysFor(DrillFocus.ORDER.toSet())
        for (key in DrillMetrics.ALL_KEYS) {
            assertTrue(key in reachable, "metric $key is not reachable from any focus key")
        }
    }

    @Test
    fun everyMappedMetricKeyIsInAllKeys() {
        for ((focus, metrics) in DrillFocus.METRICS_BY_FOCUS) {
            for (metric in metrics) {
                assertTrue(metric in DrillMetrics.ALL_KEYS, "focus $focus maps to unknown metric $metric")
            }
        }
    }
}
