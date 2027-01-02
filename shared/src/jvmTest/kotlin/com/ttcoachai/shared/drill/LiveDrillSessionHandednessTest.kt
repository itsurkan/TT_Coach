package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A left-hander (Handedness.LEFT) on mirrored footage must get the same live reps and metrics as the right-handed original. */
class LiveDrillSessionHandednessTest {

    private fun live(seq: PoseSequence2D, hand: Handedness): List<RepEvent> {
        val bands = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
        val profile = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands), aspectRatio = seq.aspectRatio, rules = emptyList(),
            handedness = hand, hipTravelMaxTorso = profile.hipTravelMaxTorso, postureSampling = profile.postureSampling, metricBands = bands
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        return reps
    }

    @Test fun leftHandedMirrorGivesSameRepsAndMetrics() {
        val s1 = TestFixturesV2.smokeBS1Mp()
        val right = live(s1, Handedness.RIGHT)
        val left = live(mirrorPose(s1), Handedness.LEFT)
        assertTrue(right.isNotEmpty(), "fixture must yield reps")
        assertEquals(right.size, left.size, "rep count")
        right.zip(left).forEach { (r, l) ->
            assertEquals(r.peakMs, l.peakMs, "peak timestamp")
            assertEquals(r.metrics.keys, l.metrics.keys, "metric keys")
            for ((k, rv) in r.metrics) {
                val lv = l.metrics.getValue(k)
                assertTrue(abs(rv - lv) <= 0.5, "metric $k right=$rv left=$lv differs by > 0.5")
            }
        }
    }

    @Test fun wrongHandOnMirroredFootageDoesNotMatch() {
        // Guard against a vacuous pass: analysing the mirrored clip as RIGHT must differ from the true result.
        val s1 = TestFixturesV2.smokeBS1Mp()
        val right = live(s1, Handedness.RIGHT)
        val wrong = live(mirrorPose(s1), Handedness.RIGHT)
        val same = right.size == wrong.size && right.zip(wrong).all { (r, w) ->
            r.metrics.all { (k, v) -> w.metrics[k]?.let { abs(it - v) <= 0.5 } == true }
        }
        assertTrue(!same, "wrong-hand analysis unexpectedly identical")
    }
}
