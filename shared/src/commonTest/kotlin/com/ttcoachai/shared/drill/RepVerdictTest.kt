package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals

class RepVerdictTest {
    private fun cue(key: String) =
        FeedbackCue(key, CueDirection.values().first(), 5.0, 2.0, MetricPrecisionPolicy.precisionFor(key))

    @Test fun noCues_isClean() =
        assertEquals(RepState.CLEAN, classify(true, emptyList()))

    @Test fun onlyQualitativeCues_isClean() {
        assertEquals(RepState.CLEAN, classify(true, listOf(cue(DrillMetrics.METRIC_STROKE_SPEED))))
        assertEquals(RepState.CLEAN, classify(true, listOf(cue(DrillMetrics.METRIC_COIL_RATIO))))
    }

    @Test fun preciseCue_isFlagged() {
        assertEquals(RepState.FLAGGED, classify(true, listOf(cue(DrillMetrics.METRIC_ELBOW_ANGLE))))
        assertEquals(
            RepState.FLAGGED,
            classify(true, listOf(cue(DrillMetrics.METRIC_STROKE_SPEED), cue(DrillMetrics.METRIC_KNEE_BEND)))
        )
    }

    @Test fun placementNotOk_isExcludedRegardlessOfCues() {
        assertEquals(RepState.EXCLUDED, classify(false, emptyList()))
        assertEquals(RepState.EXCLUDED, classify(false, listOf(cue(DrillMetrics.METRIC_ELBOW_ANGLE))))
    }
}
