package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.putHead
import com.ttcoachai.shared.analysis.putShoulders
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PersonalBaseline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The session with a camera view: synthetic strokes with a real head and a rising hand. */
class LiveDrillSessionViewTest {

    private val knee = DrillMetrics.METRIC_KNEE_BEND
    private val finish = DrillMetrics.METRIC_FINISH_HEIGHT

    /** Torso 0.25, knee about 153 deg. */
    private fun keypoints(wristX: Float, wristY: Float, headDeg: Float, armScore: Float = 1f): List<Keypoint2D> {
        val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
        putHead(kp, headDeg)
        putShoulders(kp, headDeg)
        kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, 1f)
        kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, 1f)
        kp[Coco17.RIGHT_WRIST] = Keypoint2D(wristX, wristY, 1f)
        kp[Coco17.RIGHT_KNEE] = Keypoint2D(0.51f, 0.75f, 1f)
        kp[Coco17.RIGHT_ANKLE] = Keypoint2D(0.41f, 0.95f, 1f)
        // Elbow too weak for the arm measurements; the wrist still drives stroke detection.
        kp[Coco17.RIGHT_ELBOW] = kp[Coco17.RIGHT_ELBOW].copy(score = armScore)
        return kp
    }

    private val swing = listOf(0f, 0.05f, 0.14f, 0.32f, 0.59f, 0.82f, 0.95f, 1f)

    private class Run(val session: LiveDrillSession) {
        val reps = mutableListOf<RepEvent>()
        val spoken = mutableListOf<SpokenFeedback>()
        var nowMs = 0L

        init {
            session.onRep = { reps += it }
        }
    }

    /** One drive up to [finishY] and a slow way back, too slow to be a stroke. */
    private fun Run.stroke(
        finishY: Float = 0.25f,
        headDeg: Float = 36f,
        armScore: Float = 1f,
        /** Only every 4th frame has the left shoulder, too few for a stroke angle. */
        sparseShoulder: Boolean = false
    ) {
        fun feed(progress: Float) {
            val x = 0.50f + 0.22f * progress
            val y = 0.55f + (finishY - 0.55f) * progress
            val kp = keypoints(x, y, headDeg, armScore).toMutableList()
            if (sparseShoulder && (nowMs / 100L) % 4L != 0L) {
                kp[Coco17.LEFT_SHOULDER] = kp[Coco17.LEFT_SHOULDER].copy(score = 0.1f)
            }
            spoken += session.onFrame(kp, nowMs)
            nowMs += 100L
        }
        repeat(10) { feed(0f) }
        swing.forEach { feed(it) }
        repeat(6) { feed(1f) }
        for (i in 1..40) feed(1f - i / 40f)
    }

    private fun run(
        view: ((Float?) -> CameraView?)?,
        placement: () -> Boolean = { true },
        cueKeyAllowed: (String) -> Boolean = { true }
    ) = Run(
        LiveDrillSession(
            baseline = PersonalBaseline("forehand_drive", emptyMap(), emptyMap(), 3, emptyList(), 1.0, 0L),
            aspectRatio = 1f,
            rules = emptyList(),
            cameraYawDeg = 0f,
            metricBands = mapOf(knee to 110.0..130.0),
            placementProvider = placement,
            viewProvider = view,
            cueKeyAllowed = cueKeyAllowed
        )
    )

    @Test fun withoutAViewTheSideNormCues() {
        val none = run(view = null)
        val unknown = run(view = { _ -> null })
        repeat(3) { none.stroke(); unknown.stroke() }
        assertEquals(3, none.reps.size)
        assertTrue(none.reps.all { rep -> rep.cues.single().metricKey == knee })
        assertTrue(none.spoken.isNotEmpty())
        assertEquals(none.reps, unknown.reps)
        assertEquals(none.spoken, unknown.spoken)
    }

    @Test fun sideViewKeepsTheSidePath() {
        val none = run(view = null)
        val side = run(view = { _ -> CameraView.SIDE })
        repeat(3) { none.stroke(headDeg = 0f); side.stroke(headDeg = 0f) }
        assertEquals(3, side.reps.size)
        assertEquals(none.reps, side.reps.map { it.copy(cameraView = null) })
        assertEquals(none.spoken, side.spoken)
    }

    @Test fun fortyFiveDegreesLearnsThenCuesTheLowFinishOnly() {
        val run = run(view = { _ -> CameraView.FRONT_45 })
        repeat(6) { run.stroke() }
        assertEquals(6, run.reps.size)
        assertEquals((1..6).map { SamePlaceNorm.Result.Learning(it, 6) }, run.reps.map { it.learning })
        assertTrue(run.reps.all { it.placementOk && it.cues.isEmpty() && it.cameraView == CameraView.FRONT_45 })
        assertTrue(run.spoken.isEmpty(), "learning strokes are silent: ${run.spoken}")
        assertNotNull(run.reps.first().metrics[finish])
        assertNull(run.reps.first().metrics[knee], "side-view metrics are not reported from 45 deg")

        run.stroke() // same as learnt
        assertNull(run.reps.last().learning)
        assertTrue(run.reps.last().cues.isEmpty())
        assertNull(run.spoken.single().cue) // praise

        run.stroke(finishY = 0.35f)
        val rep = run.reps.last()
        assertEquals(finish, rep.cues.single().metricKey)
        assertEquals(CueDirection.TOO_LOW, rep.cues.single().direction)
        assertEquals(rep.cues, rep.generatedCues)
        assertEquals(finish, run.spoken.last().cue?.metricKey)
        assertEquals(RepState.FLAGGED, classify(rep.placementOk, rep.generatedCues))
    }

    @Test fun disallowedKeysAreNotMeasuredOrCued() {
        val run = run(view = { _ -> CameraView.FRONT_45 }, cueKeyAllowed = { it != finish })
        repeat(6) { run.stroke() }
        run.stroke(finishY = 0.35f)
        assertNull(run.reps.last().metrics[finish])
        assertTrue(run.reps.last().cues.none { it.metricKey == finish })
    }

    private fun assertExcluded(run: Run) {
        repeat(2) { run.stroke() }
        assertEquals(2, run.reps.size)
        assertTrue(run.reps.all { !it.placementOk && it.cues.isEmpty() && it.learning == null })
        assertTrue(run.spoken.isEmpty())
    }

    @Test fun behindIsExcluded() {
        val run = run(view = { _ -> CameraView.BEHIND })
        repeat(2) { run.stroke(headDeg = -60f) }
        assertEquals(2, run.reps.size)
        assertFalse(run.reps.any { it.placementOk })
        assertTrue(run.spoken.isEmpty())
    }

    /** The head of these strokes reads 36 deg, far from FRONT. */
    @Test fun strokeThatDisagreesWithTheViewIsExcluded() = assertExcluded(run(view = { _ -> CameraView.FRONT }))

    @Test fun placementProviderStillExcludesFrontViews() =
        assertExcluded(run(view = { _ -> CameraView.FRONT_45 }, placement = { false }))

    @Test fun excludedStrokesDoNotCountForTheNorm() {
        var allowed = false
        val run = run(view = { _ -> CameraView.FRONT_45 }, placement = { allowed })
        run.stroke()
        allowed = true
        run.stroke()
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), run.reps.last().learning)
    }

    @Test fun aDrillWithoutCuesFromThisViewExcludesTheStrokes() {
        var allowed = false
        val run = run(view = { _ -> CameraView.FRONT_45 }, cueKeyAllowed = { allowed })
        assertExcluded(run)
        allowed = true
        run.stroke()
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), run.reps.last().learning)
    }

    @Test fun aStrokeWithNothingMeasuredIsNeitherPraisedNorClean() {
        // Hand heights only, so hiding the arm leaves nothing to measure.
        val heights = DrillMetrics.HAND_HEIGHT_KEYS
        val run = run(view = { _ -> CameraView.FRONT_45 }, cueKeyAllowed = { it in heights })
        run.stroke(armScore = 0.1f) // while learning: not counted
        assertFalse(run.reps.last().placementOk)
        assertNull(run.reps.last().learning)
        repeat(6) { run.stroke() }
        assertEquals(SamePlaceNorm.Result.Learning(6, 6), run.reps.last().learning)

        run.stroke(armScore = 0.1f) // while judged
        val rep = run.reps.last()
        assertFalse(rep.placementOk)
        assertTrue(rep.cues.isEmpty())
        assertEquals(RepState.EXCLUDED, classify(rep.placementOk, rep.generatedCues))
        assertTrue(run.spoken.isEmpty(), "no praise: ${run.spoken}")
    }

    @Test fun providerGetsTheStrokeAngleBeforePlacementIsAsked() {
        val calls = mutableListOf<String>()
        val angles = mutableListOf<Float?>()
        var allowed = false
        val run = run(
            view = { angle ->
                calls += "view"
                angles += angle
                allowed = true // the provider may change the placement verdict
                CameraView.FRONT_45
            },
            placement = { calls += "placement"; allowed }
        )
        repeat(2) { run.stroke() }
        assertEquals(listOf("view", "placement", "view", "placement"), calls)
        assertTrue(angles.all { it != null && kotlin.math.abs(it - 36f) < 0.5f }, "angles $angles")
        assertTrue(run.reps.all { it.placementOk })
    }

    @Test fun resetForgetsTheNorm() {
        val run = run(view = { _ -> CameraView.FRONT_45 })
        repeat(2) { run.stroke() }
        run.session.reset()
        run.stroke()
        assertEquals(SamePlaceNorm.Result.Learning(1, 6), run.reps.last().learning)
    }

    @Test fun sideStrokeWithoutAnAngleFallsBackToTheYawCheck() {
        val angles = mutableListOf<Float?>()
        val run = run(view = { angle -> angles += angle; CameraView.SIDE })
        repeat(2) { run.stroke(headDeg = 0f, sparseShoulder = true) }
        assertEquals(listOf<Float?>(null, null), angles)
        assertTrue(run.reps.all { it.placementOk && it.cues.single().metricKey == knee }, "${run.reps}")
    }

    @Test fun frontStrokeWithoutAnAngleIsExcluded() {
        val run = run(view = { _ -> CameraView.FRONT })
        repeat(2) { run.stroke(headDeg = 68f, sparseShoulder = true) }
        assertEquals(2, run.reps.size)
        assertTrue(run.reps.none { it.placementOk })
        assertTrue(run.spoken.isEmpty())
    }
}
