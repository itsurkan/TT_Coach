package com.ttcoachai.pose

import com.ttcoachai.shared.drill.RepEvent
import com.ttcoachai.shared.models.CorrectionType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for the pure helpers in [LiveTrainingController]: the metricKey ->
 * CorrectionType UI bridge and the rep -> AnalysisResult score synthesis. Both are plain
 * functions with no Android dependency, so plain JUnit (no Robolectric) suffices — the rest
 * of the controller (CameraX, TTS, Room) is Android-heavy and left to manual/instrumented
 * verification per the task brief.
 */
class LiveTrainingControllerTest {

    @Test
    fun mapMetricToCorrectionType_null_isGeneral() {
        assertEquals(CorrectionType.GENERAL, LiveTrainingController.mapMetricToCorrectionType(null))
    }

    @Test
    fun mapMetricToCorrectionType_elbowWork_isElbowBend() {
        assertEquals(
            CorrectionType.ELBOW_BEND,
            LiveTrainingController.mapMetricToCorrectionType("elbow_work")
        )
    }

    @Test
    fun mapMetricToCorrectionType_elbowWindup_isElbowWindup() {
        assertEquals(
            CorrectionType.ELBOW_WINDUP,
            LiveTrainingController.mapMetricToCorrectionType("elbow_windup")
        )
    }

    @Test
    fun mapMetricToCorrectionType_retiredElbowAngle_isGeneral() {
        assertEquals(
            CorrectionType.GENERAL,
            LiveTrainingController.mapMetricToCorrectionType("elbow_angle")
        )
    }

    @Test
    fun mapMetricToCorrectionType_torsoLean_isPosture() {
        assertEquals(
            CorrectionType.POSTURE,
            LiveTrainingController.mapMetricToCorrectionType("torso_lean")
        )
    }

    @Test
    fun mapMetricToCorrectionType_shoulderTilt_isGeneral() {
        assertEquals(
            CorrectionType.GENERAL,
            LiveTrainingController.mapMetricToCorrectionType("shoulder_tilt")
        )
    }

    @Test
    fun mapMetricToCorrectionType_shoulderAngle_isElbowPosition() {
        assertEquals(
            CorrectionType.ELBOW_POSITION,
            LiveTrainingController.mapMetricToCorrectionType("shoulder_angle")
        )
    }

    @Test
    fun mapMetricToCorrectionType_kneeBend_isKneeBend() {
        assertEquals(
            CorrectionType.KNEE_BEND,
            LiveTrainingController.mapMetricToCorrectionType("knee_bend")
        )
    }

    @Test
    fun mapMetricToCorrectionType_followThroughAngle2d_isFollowThrough() {
        assertEquals(
            CorrectionType.FOLLOW_THROUGH,
            LiveTrainingController.mapMetricToCorrectionType("follow_through_angle_2d")
        )
    }

    @Test
    fun mapMetricToCorrectionType_strokeSpeed_isStrokeSpeed() {
        assertEquals(
            CorrectionType.STROKE_SPEED,
            LiveTrainingController.mapMetricToCorrectionType("stroke_speed")
        )
    }

    @Test
    fun mapMetricToCorrectionType_shoulderTurn_isBodyRotation() {
        assertEquals(
            CorrectionType.BODY_ROTATION,
            LiveTrainingController.mapMetricToCorrectionType("shoulder_turn")
        )
    }

    @Test
    fun mapMetricToCorrectionType_unknownKey_isGeneral() {
        assertEquals(
            CorrectionType.GENERAL,
            LiveTrainingController.mapMetricToCorrectionType("some_future_metric")
        )
    }

    @Test
    fun mapMetricToCorrectionType_finishHeight_isFollowThrough() {
        assertEquals(
            CorrectionType.FOLLOW_THROUGH,
            LiveTrainingController.mapMetricToCorrectionType("finish_height")
        )
    }

    @Test
    fun mapMetricToCorrectionType_startHeight_isElbowWindup() {
        assertEquals(
            CorrectionType.ELBOW_WINDUP,
            LiveTrainingController.mapMetricToCorrectionType("start_height")
        )
    }

    private fun cue(key: String) = com.ttcoachai.shared.drill.FeedbackCue(
        key, com.ttcoachai.shared.drill.CueDirection.TOO_HIGH, 5.0, 2.0,
        com.ttcoachai.shared.drill.MetricPrecisionPolicy.precisionFor(key)
    )

    private fun rep(placementOk: Boolean = true, generated: List<com.ttcoachai.shared.drill.FeedbackCue> = emptyList()) =
        RepEvent(
            atMs = 1000L, startMs = 500L, peakMs = 750L, cueCount = generated.size,
            placementOk = placementOk, generatedCues = generated
        )

    @Test
    fun synthesizeAnalysisResult_cleanRep_scoresHundred() {
        val result = LiveTrainingController.synthesizeAnalysisResult(rep())!!
        assertEquals(100f, result.overallScore, 0.001f)
        assertEquals(1000L, result.timestamp)
    }

    @Test
    fun synthesizeAnalysisResult_qualitativeOnlyCue_staysClean() {
        val result = LiveTrainingController.synthesizeAnalysisResult(rep(generated = listOf(cue("stroke_speed"))))!!
        assertEquals(100f, result.overallScore, 0.001f)
    }

    @Test
    fun synthesizeAnalysisResult_preciseCue_scoresZero() {
        val result = LiveTrainingController.synthesizeAnalysisResult(rep(generated = listOf(cue("elbow_work"))))!!
        assertEquals(0f, result.overallScore, 0.001f)
    }

    @Test
    fun synthesizeAnalysisResult_excluded_isNotScored() {
        assertEquals(null, LiveTrainingController.synthesizeAnalysisResult(rep(placementOk = false)))
        assertEquals(
            null,
            LiveTrainingController.synthesizeAnalysisResult(rep(false, listOf(cue("elbow_work"))))
        )
    }

    @Test
    fun synthesizeAnalysisResult_learningRep_isNotScored() {
        val learning = com.ttcoachai.shared.drill.SamePlaceNorm.Result.Learning(3, 6)
        assertEquals(null, LiveTrainingController.synthesizeAnalysisResult(rep().copy(learning = learning)))
    }

    @Test
    fun synthesizeAnalysisResult_handHeightCue_scoresZero() {
        val result = LiveTrainingController.synthesizeAnalysisResult(rep(generated = listOf(cue("finish_height"))))!!
        assertEquals(0f, result.overallScore, 0.001f)
    }

    @Test
    fun accuracy_threeClean_oneFlagged_twoExcluded_is75() {
        val reps = List(3) { rep() } + rep(generated = listOf(cue("knee_bend"))) +
            List(2) { rep(placementOk = false) }
        val scored = reps.mapNotNull { LiveTrainingController.synthesizeAnalysisResult(it) }
        assertEquals(4, scored.size)
        assertEquals(75.0, com.ttcoachai.shared.session.SessionStatsCalculator.averageScore(scored), 0.001)
        assertEquals(3, com.ttcoachai.shared.session.SessionStatsCalculator.goodStrokesCount(scored))
    }
}
