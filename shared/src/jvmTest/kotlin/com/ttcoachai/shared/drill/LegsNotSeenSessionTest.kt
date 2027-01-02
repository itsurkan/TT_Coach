package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.Coco17
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What [LegsNotSeenTracker] relies on: `knee_bend` presence in live reps follows the legs, not `placementOk`. */
class LegsNotSeenSessionTest {

    private val legs = setOf(Coco17.LEFT_KNEE, Coco17.RIGHT_KNEE, Coco17.LEFT_ANKLE, Coco17.RIGHT_ANKLE)

    private fun replay(
        hideLegs: Boolean,
        cameraYawDeg: Float? = null,
        cueKeyAllowed: (String) -> Boolean = { true }
    ): List<RepEvent> {
        val seq = TestFixturesV2.smokeBS1Mp()
        val bands = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
        val profile = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands), aspectRatio = seq.aspectRatio, rules = emptyList(),
            cameraYawDeg = cameraYawDeg, hipTravelMaxTorso = profile.hipTravelMaxTorso, metricBands = bands,
            postureSampling = profile.postureSampling, cueKeyAllowed = cueKeyAllowed
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) {
            val keypoints = if (!hideLegs) f.keypoints
            else f.keypoints.mapIndexed { i, k -> if (i in legs) k.copy(score = 0f) else k }
            session.onFrame(keypoints, f.timestampMs)
        }
        return reps
    }

    @Test fun strokesWithNothingMeasuredLackKneeWhenLegsAreHidden() {
        // Only the legs are wanted, so every stroke is "nothing measured".
        val reps = replay(hideLegs = true, cueKeyAllowed = { it == DrillMetrics.METRIC_KNEE_BEND })
        assertTrue(reps.isNotEmpty())
        assertTrue(reps.none { it.placementOk })
        assertTrue(reps.none { DrillMetrics.METRIC_KNEE_BEND in it.metrics })
        val tracker = LegsNotSeenTracker()
        reps.forEach { tracker.onRep(it, kneeWanted = true) }
        assertTrue(tracker.legsNotSeen)
    }

    @Test fun strokesExcludedForCameraYawKeepKneeWhenLegsAreVisible() {
        val reps = replay(hideLegs = false, cameraYawDeg = 45f)
        assertTrue(reps.isNotEmpty())
        assertTrue(reps.none { it.placementOk })
        // Same strokes keep the knee with and without the yaw exclusion (one has too few knee frames either way).
        fun kneeByPeak(list: List<RepEvent>) = list.map { it.peakMs to (DrillMetrics.METRIC_KNEE_BEND in it.metrics) }
        val normal = replay(hideLegs = false)
        assertEquals(kneeByPeak(normal), kneeByPeak(reps))
        assertTrue(reps.count { DrillMetrics.METRIC_KNEE_BEND !in it.metrics } <= 1)
        val tracker = LegsNotSeenTracker()
        assertFalse(reps.map { tracker.onRep(it, kneeWanted = true) }.any { it })
    }
}
