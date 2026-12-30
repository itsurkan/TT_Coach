package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.analysis.BaselineRuleFactory
import com.ttcoachai.shared.models.MetricStats
import com.ttcoachai.shared.models.PersonalBaseline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CueSidePolicyTest {
    @Test fun lowerOnlyKeysRejectTooHighOnly() {
        for (k in listOf(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK)) {
            assertFalse(CueSidePolicy.allows(k, CueDirection.TOO_HIGH))
            assertTrue(CueSidePolicy.allows(k, CueDirection.TOO_LOW))
        }
        assertTrue(CueSidePolicy.allows(DrillMetrics.METRIC_KNEE_BEND, CueDirection.TOO_HIGH))
        assertEquals(
            setOf(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK, DrillMetrics.METRIC_SHOULDER_TURN),
            CueSidePolicy.LOWER_ONLY
        )
    }

    private fun baseline(vararg stats: Pair<String, MetricStats>) = PersonalBaseline(
        drillType = "forehand_drive", metricStats = stats.toMap(),
        phaseDurationsMs = mapOf("stroke_total_ms" to MetricStats(800.0, 40.0, 750.0, 850.0, 10)),
        repCount = 10, excludedRepIndices = emptyList(), qualityScore = 0.9, createdAtMs = 0L, drillerHandedness = "right"
    )

    private val stats = MetricStats(mean = 100.0, std = 5.0, min = 92.0, max = 108.0, sampleCount = 10)

    @Test fun rangeRuleCuesBelowMinButNotAboveMaxForLowerOnlyKeys() {
        for (k in listOf(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK, DrillMetrics.METRIC_KNEE_BEND)) {
            val b = baseline(k to stats)
            val rules = listOf<BaselineRule>(BaselineRule.RangeRule("r", k, min = 90.0, max = 110.0))
            val low = DrillFeedbackEngine.evaluateRep(mapOf(k to 70.0), b, rules)
            assertEquals(listOf(CueDirection.TOO_LOW), low.map { it.direction }, "$k low")
            val high = DrillFeedbackEngine.evaluateRep(mapOf(k to 140.0), b, rules)
            if (k == DrillMetrics.METRIC_KNEE_BEND) {
                assertEquals(listOf(CueDirection.TOO_HIGH), high.map { it.direction }, "$k control cues high")
            } else {
                assertTrue(high.isEmpty(), "$k must not cue above band, got $high")
            }
        }
    }

    @Test fun consistencyRuleIsOneSidedForLowerOnlyKeys() {
        for (k in listOf(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK)) {
            val b = baseline(k to stats)
            val rules = BaselineRuleFactory.defaultRules(b)
            assertTrue(DrillFeedbackEngine.evaluateRep(mapOf(k to 140.0), b, rules).isEmpty(), "$k high side silent")
            assertEquals(
                listOf(CueDirection.TOO_LOW),
                DrillFeedbackEngine.evaluateRep(mapOf(k to 60.0), b, rules).map { it.direction }
            )
        }
    }
}
