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

    @Test
    fun openMaxBandYieldsFiniteSigmaAndMeanAtMin() {
        val lo = 150.0
        val b = BandBaselineSynthesizer.fromBands(
            mapOf(DrillMetrics.METRIC_ELBOW_WINDUP to lo..Double.POSITIVE_INFINITY)
        )
        val s = b.metricStats.getValue(DrillMetrics.METRIC_ELBOW_WINDUP)
        assertEquals(lo, s.mean, 1e-9)
        assertEquals(BandBaselineSynthesizer.OPEN_MAX_SIGMA, s.std, 1e-9)
        assertEquals(DrillFeedbackEngine.DEFAULT_RANGE_SEVERITY_SCALE_DEGREES / 2, s.std, 1e-9)
        assertEquals(lo, s.max, 1e-9)
        assertTrue(s.std.isFinite() && s.mean.isFinite() && s.min.isFinite() && s.max.isFinite())
    }

    @Test
    fun openMaxBandCueSeverityIsDeltaOverOpenMaxSigma() {
        val bands = mapOf(DrillMetrics.METRIC_ELBOW_WORK to 70.0..Double.POSITIVE_INFINITY)
        val baseline = BandBaselineSynthesizer.fromBands(bands)
        val rules = com.ttcoachai.shared.analysis.BaselineRuleFactory.applyRangeOverrides(emptyList(), bands)
        val cues = DrillFeedbackEngine.evaluateRep(mapOf(DrillMetrics.METRIC_ELBOW_WORK to 50.0), baseline, rules)
        assertEquals(1, cues.size)
        assertEquals(CueDirection.TOO_LOW, cues[0].direction)
        assertEquals(20.0 / BandBaselineSynthesizer.OPEN_MAX_SIGMA, cues[0].severity, 1e-9)
        assertTrue(cues[0].severity.isFinite())
    }

    @Test
    fun openMaxBandNeverCuesAbove() {
        val bands = mapOf(DrillMetrics.METRIC_ELBOW_WINDUP to 150.0..Double.POSITIVE_INFINITY)
        val baseline = BandBaselineSynthesizer.fromBands(bands)
        val rules = com.ttcoachai.shared.analysis.BaselineRuleFactory.applyRangeOverrides(emptyList(), bands)
        for (v in listOf(150.0, 170.0, 179.9)) {
            val cues = DrillFeedbackEngine.evaluateRep(mapOf(DrillMetrics.METRIC_ELBOW_WINDUP to v), baseline, rules)
            assertTrue(cues.isEmpty(), "value $v above open min must not cue, got $cues")
        }
        val below = DrillFeedbackEngine.evaluateRep(mapOf(DrillMetrics.METRIC_ELBOW_WINDUP to 120.0), baseline, rules)
        assertEquals(1, below.size)
        assertEquals(30.0 / BandBaselineSynthesizer.OPEN_MAX_SIGMA, below[0].severity, 1e-9)
    }
}
