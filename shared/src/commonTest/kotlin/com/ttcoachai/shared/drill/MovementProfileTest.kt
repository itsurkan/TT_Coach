package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.drill.movements.ForehandDriveGeneral
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MovementProfileTest {

    private val tolerant = ForehandDriveGeneral.MOVEMENT_TOLERANT_HIP_TRAVEL

    @Test fun generalIsMovementTolerantAndSamplesAtWindup() {
        assertEquals(MovementProfile(tolerant, PostureSampling.WINDUP), MovementProfile.forKey(MovementProfile.GENERAL))
    }

    @Test fun wholeStrokeKeepsDefaultToleranceAndSamplesWholeStroke() {
        assertEquals(
            MovementProfile(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, PostureSampling.WHOLE_STROKE),
            MovementProfile.forKey(MovementProfile.WHOLE_STROKE)
        )
    }

    @Test fun unknownKeyFallsBackToDefault() {
        assertEquals(
            MovementProfile(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, PostureSampling.WINDUP),
            MovementProfile.forKey("something_else")
        )
    }

    @Test fun nullKeyFallsBackToDefault() {
        assertEquals(
            MovementProfile(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, PostureSampling.WINDUP),
            MovementProfile.forKey(null)
        )
    }

    private val rules: List<BaselineRule> = listOf(
        DrillMetrics.METRIC_KNEE_BEND, DrillMetrics.METRIC_TORSO_LEAN, DrillMetrics.METRIC_SHOULDER_ANGLE
    ).map { BaselineRule.ConsistencyRule("c_$it", it, 2.0) }

    @Test fun wholeStrokeDropsWindupSampledBaselineRules() {
        val kept = MovementProfile.forKey(MovementProfile.WHOLE_STROKE).compatibleBaselineRules(rules)
        assertEquals(listOf(DrillMetrics.METRIC_SHOULDER_ANGLE), kept.map { it.metricKey })
    }

    @Test fun windupKeepsBaselineRulesUnchanged() {
        assertSame(rules, MovementProfile.forKey(null).compatibleBaselineRules(rules))
    }
}
