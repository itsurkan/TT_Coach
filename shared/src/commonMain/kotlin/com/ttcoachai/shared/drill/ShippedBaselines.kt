package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRuleFactory
import com.ttcoachai.shared.models.MetricStats
import com.ttcoachai.shared.models.PersonalBaseline

/**
 * Curated, one-time-derived shipped baseline (docs/superpowers/specs/
 * 2026-07-27-no-calibration-shipped-baseline-design.md §1; derivation record:
 * docs/shipped-baseline-derivation.md). Two roles:
 *
 * (a) [defaultBands] seeds a new drill's editable per-metric reference bands
 *     (`CustomDrillEntity.perPhaseTargetsJson`) so a player never sees an empty editor or a
 *     hardcoded textbook figure.
 * (b) [FOREHAND_ANDRII] itself is the σ-carrier baseline `LiveDrillSession` uses in "standard"
 *     reference mode — so a qualitative-metric cue (`coil_ratio`, `stroke_speed`) ranks by
 *     Andrii's own variability instead of the crude
 *     [com.ttcoachai.shared.drill.DrillFeedbackEngine.DEFAULT_RANGE_SEVERITY_SCALE_DEGREES] fallback.
 *
 * LIMITATION (see docs/DESIGN_LIMITATIONS.md L-37, L-38): derived with the camera-yaw gate
 * consciously relaxed (`cameraYawDeg = 0f`) for this one-time editorial step — these bands
 * encode "match this recorded stroke as filmed," not a camera-agnostic universal norm; standard-
 * mode severity ranking likewise reflects Andrii's own consistency, not a player-agnostic scale.
 */
object ShippedBaselines {

    /**
     * Protocol-derived shipped default bands (production), v7. Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE]
     * (whole-stroke sampling of `knee_bend`/`torso_lean`).
     *
     * This is the forehand TOPSPIN norm of ONE player: `video_3`, `video_4` and the own clip are topspin, not
     * drive (the "protocol" in the name is historical). The drive norm is [FOREHAND_DRIVE_BANDS].
     *
     * Provenance:
     * - `knee_bend`: front leg, median over the whole stroke, pooled mean +-2 SD of 33 strokes from three own
     *   side-view clips (video_3, video_4 and one uncommitted own clip; 132.5 +- 5.3), rounded outwards.
     * - `torso_lean`: whole-stroke median; a wide band CHOSEN on the owner's own recordings (three clips give
     *   33-42, four phone recordings mostly 17-25), so it catches only gross faults.
     * - `shoulder_angle`, `elbow_windup`, `elbow_work`, `follow_through_angle_2d`: unchanged from v6. The two
     *   lower-only keys use an OPEN max (`lo..+Infinity`; see [CueSidePolicy.LOWER_ONLY] and
     *   [BandBaselineSynthesizer.OPEN_MAX_SIGMA]).
     * - No `stroke_speed`: its band (two clips) was dropped because it became the most frequent cue.
     *   `coil_ratio` is deliberately ABSENT too (no band => the metric stays silent).
     */
    val FOREHAND_PROTOCOL_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to 122.0..143.0,
        DrillMetrics.METRIC_TORSO_LEAN to 16.0..40.0,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 62.0..86.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 150.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 70.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 68.88..88.10,
    )

    /**
     * The v6 shipped bands (wind-up-sampled knee/torso, with `stroke_speed`). Kept ONLY as the "still the old
     * default" reference for a reseed migration; not comparable with whole-stroke sampling.
     */
    val FOREHAND_PROTOCOL_BANDS_V6: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to 140.0..165.0,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 62.0..86.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 150.0..Double.POSITIVE_INFINITY,
        DrillMetrics.METRIC_ELBOW_WORK to 70.0..Double.POSITIVE_INFINITY,
        DrillMetrics.METRIC_TORSO_LEAN to 26.91..37.90,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 68.88..88.10,
        DrillMetrics.METRIC_STROKE_SPEED to 3.97..5.65,
    )

    /**
     * The v5 shipped bands (pre key-frame sampling: peak-sampled elbow/shoulder/knee/torso). Kept ONLY as the
     * "still the old default" reference for the `seeded_drills_v5` key-frame reseed migration.
     */
    val FOREHAND_PROTOCOL_BANDS_V5: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_ELBOW_ANGLE to 83.50..122.88,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 18.6..46.6, // USER OVERRIDE
        DrillMetrics.METRIC_KNEE_BEND to 120.0..155.0, // USER OVERRIDE
        DrillMetrics.METRIC_TORSO_LEAN to 32.39..42.35,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 71.22..89.98,
        DrillMetrics.METRIC_STROKE_SPEED to 3.94..5.68,
    )

    /**
     * The v2 shipped bands (17 kept reps, pre-vote direction chain). Kept ONLY as the "still the
     * old default" reference for the `seeded_drills_v3` per-metric reseed of installed rows.
     */
    val FOREHAND_PROTOCOL_BANDS_V2: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_ELBOW_ANGLE to 80.8..126.1,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 18.6..46.6,
        DrillMetrics.METRIC_KNEE_BEND to 130.0..160.0,
        DrillMetrics.METRIC_TORSO_LEAN to 26.0..43.7,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 71.9..90.1,
        DrillMetrics.METRIC_STROKE_SPEED to 3.44..6.27,
    )

    /**
     * The v3 shipped bands (knee 130–160). Kept ONLY as the "still the old default" reference for
     * the `seeded_drills_v4` per-metric reseed of installed rows.
     */
    val FOREHAND_PROTOCOL_BANDS_V3: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_ELBOW_ANGLE to 83.50..122.88,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 18.6..46.6,
        DrillMetrics.METRIC_KNEE_BEND to 130.0..160.0,
        DrillMetrics.METRIC_TORSO_LEAN to 32.39..42.35,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 71.22..89.98,
        DrillMetrics.METRIC_STROKE_SPEED to 3.94..5.68,
    )

    /**
     * The forehand DRIVE (the arm stays open at the finish), where [FOREHAND_PROTOCOL_BANDS] is the norm of
     * a forehand topspin. Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE] (whole-stroke sampling).
     *
     * Provenance: three coaches' forehand drives filmed from the side in public lessons, 43 strokes
     * (10, 9, 24), MediaPipe-lite poses, front-leg knee and lean as whole-stroke medians. Every coach weighs
     * the same: mean of the coach means +- 2 * sqrt(mean within-coach variance + variance between coach means).
     * A topspin lesson, the lesson clip of the removed drill and the owner's own recordings (topspin) are
     * not used.
     * - Tested with one coach left out: 32 of 43 strokes clean (10/10, 7/9, 15/24; the misses of the last one
     *   are its deeper knee).
     * - The knee band is wide on purpose: all 9 deliberate leg faults of the owner's recordings are outside it.
     * - NO `shoulder_angle` (the coaches differ by about 30 degrees: 58, 65, 87), no `stroke_speed`,
     *   no `coil_ratio`.
     *
     * PROVISIONAL: three people, no recordings with arm mistakes, no phone run (L-64).
     */
    val FOREHAND_DRIVE_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_ELBOW_WINDUP to 154.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 43.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 95.0..118.0,
        DrillMetrics.METRIC_TORSO_LEAN to 8.0..27.0,
        DrillMetrics.METRIC_KNEE_BEND to 102.0..148.0,
    )

    /** Production default bands (seeding + standard-mode fallback). */
    fun protocolDefaultBands(): Map<String, ClosedRange<Double>> = FOREHAND_PROTOCOL_BANDS

    /** The movement profile [protocolDefaultBands] must be used with. */
    const val PROTOCOL_MOVEMENT_PROFILE = MovementProfile.WHOLE_STROKE

    val FOREHAND_ANDRII: PersonalBaseline = PersonalBaseline(
        drillType = "forehand_drive",
        metricStats = mapOf(
            DrillMetrics.METRIC_ELBOW_ANGLE to MetricStats(mean = 64.53417587280273, std = 29.928821717007263, min = 33.66743850708008, max = 119.95394134521484, sampleCount = 12),
            DrillMetrics.METRIC_SHOULDER_ANGLE to MetricStats(mean = 37.94060389200846, std = 9.023364910517047, min = 23.295503616333008, max = 52.16059112548828, sampleCount = 12),
            DrillMetrics.METRIC_KNEE_BEND to MetricStats(mean = 174.72368621826172, std = 2.431677913758513, min = 169.59434509277344, max = 176.87957763671875, sampleCount = 12),
            DrillMetrics.METRIC_TORSO_LEAN to MetricStats(mean = 3.8143043319384256, std = 1.3922928139415498, min = 2.423185110092163, max = 6.360828638076782, sampleCount = 12),
            DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to MetricStats(mean = 132.2988166809082, std = 44.34245701413729, min = 59.16209411621094, max = 169.4313201904297, sampleCount = 12),
            DrillMetrics.METRIC_STROKE_SPEED to MetricStats(mean = 9.967092275619507, std = 0.33454233928057225, min = 9.307697296142578, max = 10.531898498535156, sampleCount = 12),
            DrillMetrics.METRIC_COIL_RATIO to MetricStats(mean = 1.322065035502116, std = 0.4782544112683285, min = 0.7653630375862122, max = 2.3219175338745117, sampleCount = 12),
        ),
        phaseDurationsMs = mapOf(
            "forward_swing_ms" to MetricStats(mean = 320.1666666666667, std = 80.01117346213513, min = 221.0, max = 442.0, sampleCount = 12),
            "stroke_total_ms" to MetricStats(mean = 828.75, std = 230.27143074680762, min = 442.0, max = 1173.0, sampleCount = 12),
        ),
        repCount = 12,
        excludedRepIndices = listOf(0, 11, 12),
        qualityScore = 0.7412837894387136,
        createdAtMs = 1785249184303L,
        drillerHandedness = "right"
    )

    /**
     * NO production references (kept for tests/harness and as the "old default" the reseed
     * recognises). `mean ± 2σ` per metric (rounded to 2 decimals — enough resolution for `coil_ratio`/
     * `stroke_speed`, whose values are typically < 10, while degree metrics still read cleanly).
     * Seeded verbatim into a new drill's `perPhaseTargetsJson` at creation time (Task F) — this
     * is NOT a runtime fallback re-applied to every empty editor field; a band a player
     * deliberately leaves blank stays silent (see `BaselineRuleFactory.applyRangeOverrides`).
     */
    fun defaultBands(): Map<String, ClosedRange<Double>> =
        DrillMetrics.ALL_KEYS.mapNotNull { key ->
            val stats = FOREHAND_ANDRII.metricStats[key] ?: return@mapNotNull null
            val spread = BaselineRuleFactory.DEFAULT_CONSISTENCY_K_SIGMA * stats.std
            key to round2(stats.mean - spread)..round2(stats.mean + spread)
        }.toMap()

    private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
