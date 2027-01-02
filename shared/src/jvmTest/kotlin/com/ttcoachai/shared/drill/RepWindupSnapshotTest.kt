package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Snapshot regression: the "start" slot must show the wind-up, not the previous drive's finish. */
class RepWindupSnapshotTest {
    private fun dist(a: Keypoint2D, b: Keypoint2D, ar: Float) =
        hypot(((a.x - b.x) * ar).toDouble(), (a.y - b.y).toDouble())

    @Test
    fun windupIsFarFromEndPoseWhileValleyStartIsNot() {
        val seq = TestFixturesV2.smokeBS1Mp()
        val ar = seq.aspectRatio
        val bands = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
        val profile = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands), aspectRatio = ar, rules = emptyList(),
            hipTravelMaxTorso = profile.hipTravelMaxTorso, postureSampling = profile.postureSampling, metricBands = bands
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        assertTrue(reps.size >= 8, "need a real rep set, got ${reps.size}")

        val w = Coco17.RIGHT_WRIST
        val ratios = reps.filter { it.windupKeypoints.isNotEmpty() }.map {
            val dStart = dist(it.startKeypoints[w], it.endKeypoints[w], ar)
            val dWind = dist(it.windupKeypoints[w], it.endKeypoints[w], ar)
            dWind / maxOf(dStart, 1e-3)
        }.sorted()
        assertEquals(reps.size, ratios.size, "every rep carries a wind-up pose")
        val median = ratios[ratios.size / 2]
        println("WINDUP ratios median=$median min=${ratios.first()} n=${ratios.size}")
        // Median (robust to a few tracking-glitch reps): wind-up wrist at least 2x farther from the end
        // pose than the valley start. Probe on 3ec103ce showed ~5x; 2x leaves margin.
        assertTrue(median >= 2.0, "median windup/start distance ratio $median")
    }
}
