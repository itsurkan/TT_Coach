package com.ttcoachai.shared.models

import com.ttcoachai.shared.analysis.BaselineRuleFactory
import com.ttcoachai.shared.drill.DrillFeedbackEngine
import com.ttcoachai.shared.drill.DrillMetrics
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BaselineCompatibilityTest {
    private fun baseline(vararg keys: String) = PersonalBaseline(
        drillType = "forehand_drive_rtm",
        metricStats = keys.associateWith { MetricStats(1.0, 0.1, 0.5, 1.5, 6) },
        phaseDurationsMs = emptyMap(),
        repCount = 6,
        excludedRepIndices = emptyList(),
        qualityScore = 0.9,
        createdAtMs = 0L
    )

    @Test fun baselineWithElbowWindupIsUsable() {
        assertTrue(BaselineCompatibility.usesKeyFrameMetrics(baseline(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_KNEE_BEND)))
    }

    @Test fun preKeyFrameBaselineIsNotUsable() {
        assertFalse(BaselineCompatibility.usesKeyFrameMetrics(baseline(DrillMetrics.METRIC_ELBOW_ANGLE, DrillMetrics.METRIC_KNEE_BEND)))
    }

    @Test fun keyFrameBaselineWithoutElbowWindupIsStillUsable() {
        assertTrue(BaselineCompatibility.usesKeyFrameMetrics(baseline(DrillMetrics.METRIC_KNEE_BEND, DrillMetrics.METRIC_TORSO_LEAN)))
    }

    @Test fun anyBaselineCarryingElbowAngleIsNotUsable() {
        assertFalse(BaselineCompatibility.usesKeyFrameMetrics(baseline(DrillMetrics.METRIC_ELBOW_ANGLE, DrillMetrics.METRIC_ELBOW_WINDUP)))
    }

    @Test fun baselineWithoutShoulderTurnStaysUsableAndSilentForIt() {
        // Stored before the shoulder turn existed: it holds the old width ratio instead.
        val old = baseline(DrillMetrics.METRIC_ELBOW_WINDUP, "coil_ratio")
        assertTrue(BaselineCompatibility.usesKeyFrameMetrics(old))
        val cues = DrillFeedbackEngine.evaluateRep(
            mapOf(DrillMetrics.METRIC_SHOULDER_TURN to 5.0), old, BaselineRuleFactory.defaultRules(old)
        )
        assertTrue(cues.isEmpty())
    }
}
