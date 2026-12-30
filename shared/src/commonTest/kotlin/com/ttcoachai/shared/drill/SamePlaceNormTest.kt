package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SamePlaceNormTest {

    private val norm = SamePlaceNorm()
    private val finish = DrillMetrics.METRIC_FINISH_HEIGHT
    private val start = DrillMetrics.METRIC_START_HEIGHT
    private val lean = DrillMetrics.METRIC_TORSO_LEAN
    private val elbow = DrillMetrics.METRIC_ELBOW_WINDUP

    private fun usual() = mapOf(finish to 0.20, start to -0.10, lean to 20.0, elbow to 100.0)

    private fun learn(view: CameraView = CameraView.FRONT_45, angle: Float = 36f, metrics: Map<String, Double> = usual()) {
        repeat(6) { i ->
            val result = norm.offer(view, angle, metrics)
            assertEquals(SamePlaceNorm.Result.Learning(i + 1, 6), result)
        }
    }

    private fun judge(metrics: Map<String, Double>, view: CameraView = CameraView.FRONT_45, angle: Float = 36f) =
        assertIs<SamePlaceNorm.Result.Judged>(norm.offer(view, angle, metrics)).cues

    @Test fun rulesPerView() {
        assertEquals(setOf(finish, start, lean, elbow), ViewCuePolicy.samePlaceRules(CameraView.FRONT_45).keys)
        assertEquals(setOf(finish, start), ViewCuePolicy.samePlaceRules(CameraView.FRONT).keys)
        assertTrue(ViewCuePolicy.samePlaceRules(CameraView.SIDE).isEmpty())
        assertTrue(ViewCuePolicy.samePlaceRules(CameraView.BEHIND).isEmpty())
    }

    @Test fun usualStrokeAfterLearningIsClean() {
        learn()
        assertTrue(judge(usual()).isEmpty())
    }

    @Test fun deviationsCueOnlyInTheAllowedDirectionsSortedBySeverity() {
        learn()
        // Wrong directions: higher finish, lower start, wider elbow.
        assertTrue(judge(usual() + mapOf(finish to 0.80, start to -0.60, elbow to 140.0)).isEmpty())

        val cues = judge(usual() + mapOf(finish to -0.40, start to 0.20, lean to 34.0, elbow to 70.0))
        assertEquals(listOf(finish, elbow, start, lean), cues.map { it.metricKey })
        assertEquals(
            listOf(CueDirection.TOO_LOW, CueDirection.TOO_LOW, CueDirection.TOO_HIGH, CueDirection.TOO_HIGH),
            cues.map { it.direction }
        )
        assertEquals(3.0, cues[0].severity, 1e-9)
        assertEquals(-0.60, cues[0].deltaFromMean, 1e-9)
        assertTrue(cues.all { it.precision == MetricPrecision.QUALITATIVE })
        assertEquals(CueDirection.TOO_LOW, judge(usual() + (lean to 5.0)).single().direction)
    }

    @Test fun deltaWithinToleranceIsSilent() {
        learn()
        assertTrue(judge(usual() + mapOf(finish to 0.01, lean to 31.0)).isEmpty())
    }

    @Test fun normIsTheMedian() {
        for (v in listOf(0.20, 0.22, 0.24, 0.26, 0.28, 0.30)) norm.offer(CameraView.FRONT, 68f, mapOf(finish to v))
        assertTrue(judge(mapOf(finish to 0.06), CameraView.FRONT, 68f).isEmpty()) // 0.25 - 0.06 < 0.20
        assertEquals(1, judge(mapOf(finish to 0.04), CameraView.FRONT, 68f).size)
    }

    @Test fun aMetricThatSpreadsWiderThanItsToleranceStaysSilent() {
        // p80 - p20 of lean is 30 deg; finish is steady.
        for (v in listOf(5.0, 5.0, 20.0, 20.0, 35.0, 35.0)) norm.offer(CameraView.FRONT_45, 36f, mapOf(finish to 0.2, lean to v))
        assertEquals(listOf(finish), judge(mapOf(finish to -0.3, lean to 80.0)).map { it.metricKey })
    }

    @Test fun spreadUsesLinearPercentiles() {
        // Sorted 0..5 steps of d: p80 - p20 = 4d - 1d = 3d; tolerance 0.20.
        repeat(6) { norm.offer(CameraView.FRONT, 68f, mapOf(finish to it * 0.066)) }
        assertEquals(1, judge(mapOf(finish to -0.5), CameraView.FRONT, 68f).size)
        norm.reset()
        repeat(6) { norm.offer(CameraView.FRONT, 68f, mapOf(finish to it * 0.067)) }
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), norm.offer(CameraView.FRONT, 68f, mapOf(finish to 0.0)))
    }

    @Test fun aMetricNeedsFiveValues() {
        repeat(6) { norm.offer(CameraView.FRONT_45, 36f, if (it < 4) mapOf(finish to 0.2, lean to 20.0) else mapOf(finish to 0.2)) }
        assertEquals(listOf(finish), judge(mapOf(finish to -0.3, lean to 60.0)).map { it.metricKey })
    }

    @Test fun noUsableMetricStartsAgain() {
        repeat(5) { norm.offer(CameraView.FRONT, 68f, mapOf(finish to it * 0.5)) }
        assertEquals(SamePlaceNorm.Result.Learning(6, 6), norm.offer(CameraView.FRONT, 68f, mapOf(finish to 2.5)))
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), norm.offer(CameraView.FRONT, 68f, usual()))
    }

    private fun lowFinish() = usual() + (finish to -0.4)

    private fun assertNormKept() = assertTrue(judge(usual()).isEmpty())

    private fun assertNormDropped() =
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), norm.offer(CameraView.FRONT_45, 36f, usual()))

    @Test fun sameCueEightTimesInARowDropsTheNorm() {
        learn()
        repeat(8) { assertEquals(listOf(finish), judge(lowFinish()).map { it.metricKey }) }
        assertNormDropped()
    }

    @Test fun aStrokeWithoutTheCueBreaksTheRun() {
        learn()
        repeat(7) { judge(lowFinish()) }
        judge(usual())
        repeat(7) { judge(lowFinish()) }
        assertNormKept()
    }

    @Test fun theOtherDirectionStartsAnotherRun() {
        learn()
        repeat(7) { judge(usual() + (lean to 40.0)) }
        judge(usual() + (lean to 0.0))
        assertNormKept()
    }

    @Test fun aStrokeWithoutThatMetricNeitherCountsNorBreaks() {
        learn()
        repeat(7) { judge(lowFinish()) }
        judge(usual() - finish)
        assertEquals(1, judge(lowFinish()).size)
        assertNormDropped()
    }

    @Test fun aStrokeWithNoNormMetricIsUnmeasured() {
        learn(metrics = mapOf(finish to 0.2))
        assertEquals(SamePlaceNorm.Result.Unmeasured, norm.offer(CameraView.FRONT_45, 36f, mapOf(lean to 20.0)))
        assertEquals(SamePlaceNorm.Result.Unmeasured, norm.offer(CameraView.FRONT_45, 36f, emptyMap()))
        assertTrue(judge(mapOf(finish to 0.2)).isEmpty())
    }

    @Test fun anUnmeasuredStrokeDoesNotCountTowardsLearning() {
        assertEquals(SamePlaceNorm.Result.Unmeasured, norm.offer(CameraView.FRONT_45, 36f, emptyMap()))
        learn()
    }

    @Test fun cuesAreAvailableOnlyWithAnAllowedKey() {
        val none: (String) -> Boolean = { false }
        val leanOnly: (String) -> Boolean = { it == lean }
        assertTrue(ViewCuePolicy.hasCues(CameraView.SIDE, none))
        assertFalse(ViewCuePolicy.hasCues(CameraView.BEHIND) { true })
        assertTrue(ViewCuePolicy.hasCues(CameraView.FRONT_45, leanOnly))
        assertFalse(ViewCuePolicy.hasCues(CameraView.FRONT, leanOnly))
        assertFalse(ViewCuePolicy.hasCues(CameraView.FRONT_45, none))
    }

    @Test fun movedPhoneDropsTheNorm() {
        learn(angle = 36f)
        judge(usual(), angle = 53f)
        judge(usual(), angle = 53f)
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), norm.offer(CameraView.FRONT_45, 53f, usual()))
    }

    @Test fun oneTurnedStrokeDoesNotDropTheNorm() {
        learn(angle = 36f)
        judge(usual(), angle = 36f)
        judge(usual(), angle = 55f)
        judge(usual(), angle = 36f)
        judge(usual(), angle = 50f) // median of the last three is 50: 14 deg
    }

    @Test fun normsOfDifferentViewsAreKeptSideBySide() {
        learn(CameraView.FRONT_45)
        learn(CameraView.FRONT, angle = 68f, metrics = mapOf(finish to 0.6, start to 0.0))
        assertTrue(judge(usual()).isEmpty())
        assertEquals(listOf(finish), judge(mapOf(finish to 0.2), CameraView.FRONT, 68f).map { it.metricKey })
        norm.reset()
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), norm.offer(CameraView.FRONT_45, 36f, usual()))
    }
}
