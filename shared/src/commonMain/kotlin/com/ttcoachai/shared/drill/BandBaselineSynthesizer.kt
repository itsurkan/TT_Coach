package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.MetricStats
import com.ttcoachai.shared.models.PersonalBaseline

/**
 * Builds a σ-carrier [PersonalBaseline] from a drill's own metric bands, for the "standard"
 * (uncalibrated) reference mode. In that mode `DrillFeedbackEngine.evaluateRep` reads the baseline
 * ONLY for `metricStats[key].std` (severity = |distance outside band| / std); rules are the
 * drill's band `RangeRule`s, so no baseline mean is ever compared. Using the drill's own band
 * width keeps severity consistent with the bands the player actually sees/edits, instead of
 * borrowing another player's variability (`ShippedBaselines.FOREHAND_ANDRII`, L-37/L-38/L-43).
 *
 * Per metric: `mean = (lo+hi)/2`, `std = (hi-lo)/4`, so `mean ± 2σ` round-trips to the band
 * (the `BaselineRuleFactory.DEFAULT_CONSISTENCY_K_SIGMA = 2` convention). Zero/inverted-width
 * bands floor at [MIN_SIGMA] so severity never divides by zero.
 *
 * Everything else is a documented sentinel: this is NOT a calibration result.
 *  - `repCount = SENTINEL_REP_COUNT` (passes any min-rep check),
 *  - `qualityScore = 1.0`, `excludedRepIndices = []`, `phaseDurationsMs = {}`,
 *  - `createdAtMs = 0`, `drillerHandedness = null`, `drillType = "band_synthesized"`.
 * Per-metric `min`/`max` are set to the band edges, `sampleCount = SENTINEL_REP_COUNT`.
 * An open-max band (`hi = +Infinity`) gets `mean = lo`, `std = [OPEN_MAX_SIGMA]`, `max = lo` (all finite).
 * Camera yaw is not stored on [PersonalBaseline]; callers pass their own yaw to the session.
 */
object BandBaselineSynthesizer {

    const val SENTINEL_REP_COUNT: Int = 100
    const val MIN_SIGMA: Double = 1e-3
    const val DRILL_TYPE: String = "band_synthesized"

    /**
     * σ for an OPEN-max band (`lo..+Inf`, lower-only metrics): there is no width to derive σ from, so use the
     * engine's own range-severity scale / 2 — severity = |distance below min| / OPEN_MAX_SIGMA, i.e. the same
     * as the engine's `DEFAULT_RANGE_SEVERITY_SCALE_DEGREES` convention (10 deg below min = severity 2).
     */
    const val OPEN_MAX_SIGMA: Double = DrillFeedbackEngine.DEFAULT_RANGE_SEVERITY_SCALE_DEGREES / 2

    fun fromBands(bands: Map<String, ClosedRange<Double>>): PersonalBaseline {
        val stats = bands.mapValues { (_, band) ->
            val lo = band.start
            val hi = band.endInclusive
            if (hi.isInfinite()) {
                return@mapValues MetricStats(mean = lo, std = OPEN_MAX_SIGMA, min = lo, max = lo, sampleCount = SENTINEL_REP_COUNT)
            }
            MetricStats(
                mean = (lo + hi) / 2.0,
                std = maxOf((hi - lo) / 4.0, MIN_SIGMA),
                min = lo,
                max = hi,
                sampleCount = SENTINEL_REP_COUNT
            )
        }
        return PersonalBaseline(
            drillType = DRILL_TYPE,
            metricStats = stats,
            phaseDurationsMs = emptyMap(),
            repCount = SENTINEL_REP_COUNT,
            excludedRepIndices = emptyList(),
            qualityScore = 1.0,
            createdAtMs = 0L
        )
    }
}
