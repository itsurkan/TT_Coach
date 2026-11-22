package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BandBaselineSynthesizerTest {

    @Test
    fun meanAndSigmaRoundTripToBand() {
        val bands = mapOf(
            DrillMetrics.METRIC_ELBOW_ANGLE to 40.0..120.0,
            DrillMetrics.METRIC_STROKE_SPEED to 8.5..11.5
        )
        val b = BandBaselineSynthesizer.fromBands(bands)
        for ((key, band) in bands) {
            val s = b.metricStats.getValue(key)
            assertEquals((band.start + band.endInclusive) / 2, s.mean, 1e-9)
            assertEquals((band.endInclusive - band.start) / 4, s.std, 1e-9)
            assertEquals(band.start, s.mean - 2 * s.std, 1e-9)
            assertEquals(band.endInclusive, s.mean + 2 * s.std, 1e-9)
        }
    }

    @Test
    fun defaultBandsRoundTrip() {
        val bands = ShippedBaselines.defaultBands()
        val b = BandBaselineSynthesizer.fromBands(bands)
        assertEquals(bands.keys, b.metricStats.keys)
        for ((key, band) in bands) {
            val s = b.metricStats.getValue(key)
            assertEquals(band.start, s.mean - 2 * s.std, 1e-9)
            assertEquals(band.endInclusive, s.mean + 2 * s.std, 1e-9)
        }
    }

    @Test
    fun zeroWidthBandGetsSigmaFloor() {
        val b = BandBaselineSynthesizer.fromBands(mapOf(DrillMetrics.METRIC_KNEE_BEND to 170.0..170.0))
        val s = b.metricStats.getValue(DrillMetrics.METRIC_KNEE_BEND)
        assertEquals(170.0, s.mean, 1e-9)
        assertTrue(s.std >= BandBaselineSynthesizer.MIN_SIGMA && s.std > 0.0)
    }

    @Test
    fun sentinelsAreSet() {
        val b = BandBaselineSynthesizer.fromBands(emptyMap())
        assertTrue(b.repCount >= BandBaselineSynthesizer.SENTINEL_REP_COUNT)
        assertTrue(b.metricStats.isEmpty())
        assertTrue(b.phaseDurationsMs.isEmpty())
    }
}
