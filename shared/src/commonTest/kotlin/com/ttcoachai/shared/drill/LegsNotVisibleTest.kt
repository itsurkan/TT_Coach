package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.putHead
import com.ttcoachai.shared.analysis.putShoulders
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PersonalBaseline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** No leg analysis when the legs are not in the picture. */
class LegsNotVisibleTest {

    private val knee = DrillMetrics.METRIC_KNEE_BEND
    private val arm = DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D

    /** Both knees about 153 deg when the ankle is where the camera really sees it. */
    private val visible = Keypoint2D(0.41f, 0.95f, 1f)
    private val hidden = Keypoint2D(0.41f, 0.95f, 0.1f)
    private val pinned = Keypoint2D(0.41f, 1.0f, 0.6f)

    private val swing = listOf(0f, 0.05f, 0.14f, 0.32f, 0.59f, 0.82f, 0.95f, 1f)

    private fun keypoints(progress: Float, ankle: Keypoint2D): List<Keypoint2D> {
        val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
        putHead(kp, 0f)
        putShoulders(kp, 0f)
        kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, 1f)
        kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, 1f)
        kp[Coco17.RIGHT_WRIST] = Keypoint2D(0.50f + 0.22f * progress, 0.55f - 0.30f * progress, 1f)
        kp[Coco17.LEFT_KNEE] = Keypoint2D(0.51f, 0.75f, 1f)
        kp[Coco17.RIGHT_KNEE] = Keypoint2D(0.51f, 0.75f, 1f)
        kp[Coco17.LEFT_ANKLE] = ankle
        kp[Coco17.RIGHT_ANKLE] = ankle
        return kp
    }

    private class Result(val reps: List<RepEvent>, val spoken: List<SpokenFeedback>)

    /** Three drives, each with a slow way back; [ankle] is asked for every frame index. */
    private fun run(
        bands: Map<String, ClosedRange<Double>>,
        sampling: PostureSampling = PostureSampling.WHOLE_STROKE,
        ankle: (Int) -> Keypoint2D
    ): Result {
        val session = LiveDrillSession(
            baseline = PersonalBaseline("forehand_drive", emptyMap(), emptyMap(), 3, emptyList(), 1.0, 0L),
            aspectRatio = 1f,
            rules = emptyList(),
            cameraYawDeg = 0f,
            metricBands = bands,
            postureSampling = sampling
        )
        val reps = mutableListOf<RepEvent>()
        val spoken = mutableListOf<SpokenFeedback>()
        session.onRep = { reps += it }
        var i = 0
        fun feed(progress: Float) {
            spoken += session.onFrame(keypoints(progress, ankle(i)), i * 100L)
            i++
        }
        repeat(3) {
            repeat(10) { feed(0f) }
            swing.forEach { feed(it) }
            repeat(6) { feed(1f) }
            for (step in 1..40) feed(1f - step / 40f)
        }
        return Result(reps, spoken)
    }

    private val legsOnly = mapOf(knee to 110.0..130.0)

    private fun assertNotJudged(result: Result) {
        assertEquals(3, result.reps.size)
        assertTrue(result.reps.none { knee in it.metrics })
        assertTrue(result.reps.all { !it.placementOk && it.cues.isEmpty() && it.generatedCues.isEmpty() })
        assertTrue(result.spoken.isEmpty(), "nothing to say: ${result.spoken}")
    }

    @Test fun hiddenAnklesInALegsOnlyDrillAreNotJudged() =
        assertNotJudged(run(legsOnly) { hidden })

    @Test fun hiddenAnklesLeaveTheArmCuesWorking() {
        val result = run(legsOnly + (arm to 21.0..22.0)) { hidden }
        assertEquals(3, result.reps.size)
        assertTrue(result.reps.none { knee in it.metrics })
        assertTrue(result.reps.all { it.placementOk && it.cues.single().metricKey == arm })
        assertTrue(result.spoken.isNotEmpty())
    }

    @Test fun anklesSeenInOneFrameOfEightGiveNoKneeValue() {
        assertNotJudged(run(legsOnly) { if (it % 8 == 0) visible else hidden })
        assertNotJudged(run(legsOnly, PostureSampling.WINDUP) { if (it % 8 == 0) visible else hidden })
    }

    @Test fun anklesPinnedToThePictureEdgeGiveNoKneeValue() {
        assertNotJudged(run(legsOnly) { pinned })
        assertNotJudged(run(legsOnly, PostureSampling.WINDUP) { pinned })
    }

    @Test fun aFewPinnedFramesDoNotChangeTheVerdict() {
        val clean = run(legsOnly) { visible }
        val result = run(legsOnly) { if (it % 10 == 0) pinned else visible }
        assertEquals(3, result.reps.size)
        assertEquals(clean.reps.map { it.metrics.getValue(knee) }, result.reps.map { it.metrics.getValue(knee) })
        assertEquals(clean.reps.map { it.cues }, result.reps.map { it.cues })
        assertFalse(result.reps.any { !it.placementOk })
    }
}
