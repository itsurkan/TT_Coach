package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.Handedness
import kotlin.test.Test
import kotlin.test.assertTrue

/** Live replay with the shipped key-frame bands (incl. open-max lower-only keys): cues must carry finite severity/deltas. */
class LiveDrillSessionOpenBandSmokeTest {

    @Test
    fun shippedBandsProduceNoNanOrInfiniteCueValues() {
        val seq = TestFixturesV2.smokeBS1Mp()
        val bands = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
        val profile = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands), aspectRatio = seq.aspectRatio,
            rules = com.ttcoachai.shared.analysis.BaselineRuleFactory.applyRangeOverrides(emptyList(), bands),
            handedness = Handedness.RIGHT, hipTravelMaxTorso = profile.hipTravelMaxTorso, postureSampling = profile.postureSampling,
            metricBands = bands
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        assertTrue(reps.isNotEmpty(), "fixture must yield reps")
        for (r in reps) for (c in r.cues) {
            assertTrue(c.severity.isFinite(), "severity ${c.severity} for ${c.metricKey}")
            assertTrue(c.deltaFromMean.isFinite(), "delta ${c.deltaFromMean} for ${c.metricKey}")
            assertTrue(
                !(c.metricKey in CueSidePolicy.LOWER_ONLY && c.direction == CueDirection.TOO_HIGH),
                "lower-only ${c.metricKey} must never cue TOO_HIGH"
            )
        }
    }
}
