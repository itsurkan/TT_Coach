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
        assertEquals(RepState.CLEAN, classify(true, listOf(cue(DrillMetrics.METRIC_SHOULDER_TURN))))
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

class RepVerdictViewTest {

    private fun cue(key: String) = FeedbackCue(key, CueDirection.TOO_LOW, -1.0, 2.0, MetricPrecision.QUALITATIVE)

    @kotlin.test.Test
    fun handHeightCuesFlagTheRepThoughQualitative() {
        for (key in DrillMetrics.HAND_HEIGHT_KEYS) {
            kotlin.test.assertEquals(RepState.FLAGGED, classify(true, listOf(cue(key))))
        }
        kotlin.test.assertEquals(RepState.CLEAN, classify(true, listOf(cue(DrillMetrics.METRIC_STROKE_SPEED), cue(DrillMetrics.METRIC_SHOULDER_TURN))))
    }

    @kotlin.test.Test
    fun learningStrokeIsNotJudged() {
        kotlin.test.assertEquals(RepState.EXCLUDED, classify(true, emptyList(), isLearning = true))
    }
}
