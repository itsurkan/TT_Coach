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
 *     reference mode — so a qualitative-metric cue (`shoulder_turn`, `stroke_speed`) ranks by
 *     Andrii's own variability instead of the crude
 *     [com.ttcoachai.shared.drill.DrillFeedbackEngine.DEFAULT_RANGE_SEVERITY_SCALE_DEGREES] fallback.
 *
 * LIMITATION (see docs/DESIGN_LIMITATIONS.md L-37, L-38): derived with the camera-yaw gate
 * consciously relaxed (`cameraYawDeg = 0f`) for this one-time editorial step — these bands
 * encode "match this recorded stroke as filmed," not a camera-agnostic universal norm; standard-
 * mode severity ranking likewise reflects Andrii's own consistency, not a player-agnostic scale.
 */
object ShippedBaselines {

    /*
     * The 85% rule for the five built-in drills: one drill trains one technique, so each band is the narrowest
     * interval that holds on at least 85% of the strokes of EVERY source video and of every scene of it with at
     * least 10 strokes (lower-only: the highest minimum), moved inwards by the cue deadband and rounded outwards.
     * If a band cannot be narrow, split the drill or drop the video; never widen. Seven bands at 85% add up, so
     * far fewer than 85% of strokes get no cue at all.
     *
     * All five are valid only with [PROTOCOL_MOVEMENT_PROFILE] (whole-stroke sampling of `knee_bend` and
     * `torso_lean`), have no `stroke_speed`, and are PROVISIONAL (L-64).
     */

    /**
     * Forehand topspin, low stance (production default). Norm of one person: `_D0FurWO_l0`, 37 strokes
     * in two scenes, 20 with no cue.
     */
    val FOREHAND_TOPSPIN_LOW_STANCE_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 89.0..100.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 99.0..112.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 169.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 60.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_TORSO_LEAN to 7.0..18.0,
        DrillMetrics.METRIC_KNEE_BEND to 103.0..120.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 59.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /** Forehand topspin, short swing. Norm of one person: `-KqSH_FC6o8`, 8 strokes, 5 with no cue. */
    val FOREHAND_TOPSPIN_SHORT_SWING_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 78.0..85.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 110.0..122.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 149.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 25.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_TORSO_LEAN to 2.0..9.0,
        DrillMetrics.METRIC_KNEE_BEND to 133.0..140.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 38.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * The v7 shipped bands: the topspin norm of ONE player, the owner. Used as the "still the old default"
     * reference for the `seeded_drills_v9` and `v13` migrations and for tests on the owner's recordings.
     *
     * Provenance:
     * - `video_3`, `video_4` and the own clip are topspin, not drive (the "protocol" in the name is historical).
     * - `knee_bend`: front leg, median over the whole stroke, pooled mean +-2 SD of 33 strokes from three own
     *   side-view clips (video_3, video_4 and one uncommitted own clip; 132.5 +- 5.3), rounded outwards.
     * - `torso_lean`: whole-stroke median; a wide band CHOSEN on the owner's own recordings (three clips give
     *   33-42, four phone recordings mostly 17-25), so it catches only gross faults.
     * - `shoulder_angle`, `elbow_windup`, `elbow_work`, `follow_through_angle_2d`: unchanged from v6. The two
     *   lower-only keys use an OPEN max (`lo..+Infinity`; see [CueSidePolicy.LOWER_ONLY] and
     *   [BandBaselineSynthesizer.OPEN_MAX_SIGMA]).
     * - `shoulder_turn` (lower-only, open max): minimum = mean of the per-clip medians minus 2 robust SD
     *   (within-clip MAD x 1.4826 and between-clip spread), rounded. 34 strokes of three own side clips, clip
     *   medians 48, 50, 62; one non-stroke (player leaving the frame) and one stroke with a cut-off finish
     *   were dropped before computing.
     * - No `stroke_speed`: its band (two clips) was dropped because it became the most frequent cue.
     */
    val FOREHAND_PROTOCOL_BANDS_V7: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to 122.0..143.0,
        DrillMetrics.METRIC_TORSO_LEAN to 16.0..40.0,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 62.0..86.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 150.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 70.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 68.88..88.10,
        DrillMetrics.METRIC_SHOULDER_TURN to 33.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * Forehand topspin, big swing. Norm of one person (the owner): three own clips of 9, 17 and 10 strokes,
     * 6, 10 and 10 with no cue.
     */
    val FOREHAND_TOPSPIN_BIG_SWING_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 63.0..76.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 70.0..79.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 133.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 57.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_TORSO_LEAN to 35.0..42.0,
        DrillMetrics.METRIC_KNEE_BEND to 126.0..137.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 51.0..Double.POSITIVE_INFINITY, // lower-only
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
     * Forehand drive, upper arm LOWER at the finish. Norm of two people: `GLDK9kKicGc` and `EmYKJLEgSxE`,
     * 23 strokes, 16 with no cue.
     */
    val FOREHAND_DRIVE_LOW_ARM_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 62.0..70.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 102.0..109.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 152.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 49.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_TORSO_LEAN to 15.0..22.0,
        DrillMetrics.METRIC_KNEE_BEND to 124.0..138.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 32.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * Forehand drive, upper arm HIGHER at the finish. Norm of one person: `lLsepKnpWOE`, 30 strokes,
     * 18 with no cue.
     */
    val FOREHAND_DRIVE_HIGH_ARM_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 86.0..94.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 107.0..113.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 159.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 49.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_TORSO_LEAN to 13.0..20.0,
        DrillMetrics.METRIC_KNEE_BEND to 111.0..118.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 51.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * The POOLED forehand drive norm of the three lessons above. No built-in drill uses it: it is only the
     * default for a drill id with no row, where the technique is unknown (e.g. an old `forehand_drive`
     * session). Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE].
     *
     * Provenance: 43 strokes (10, 9, 24) of the three drive lessons, every coach weighing the same: mean of the
     * lesson means +- 2 * sqrt(mean within-lesson variance + variance between lesson means). It mixes two techniques, so it has NO `shoulder_angle` (the coaches
     * average 58, 65, 87 degrees) and a wide knee band. No `stroke_speed`. No `shoulder_turn` either, so it stays
     * silent: the coaches' medians are 29, 40 and 53 degrees, and with an unknown technique no single minimum
     * fits them.
     */
    val FOREHAND_DRIVE_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_ELBOW_WINDUP to 154.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 43.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 95.0..118.0,
        DrillMetrics.METRIC_TORSO_LEAN to 8.0..27.0,
        DrillMetrics.METRIC_KNEE_BEND to 102.0..148.0,
    )

    // Every earlier default of each built-in drill, per metric: the "still the old default" reference for the
    // `seeded_drills_v13` migration.

    val TOPSPIN_LOW_STANCE_EARLIER_DEFAULTS: Map<String, List<ClosedRange<Double>>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to listOf(97.0..148.0, 103.0..119.0, 100.0..114.0),
        DrillMetrics.METRIC_TORSO_LEAN to listOf(-1.0..17.0, -1.0..23.0, 8.0..18.0, 9.0..15.0),
        DrillMetrics.METRIC_SHOULDER_ANGLE to listOf(61.0..125.0, 50.0..125.0, 83.0..103.0, 91.0..103.0),
        DrillMetrics.METRIC_ELBOW_WINDUP to atLeast(129.0, 170.0),
        DrillMetrics.METRIC_ELBOW_WORK to atLeast(10.0, 58.0),
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to listOf(89.0..137.0, 20.0..137.0, 99.0..116.0, 99.0..114.0),
        DrillMetrics.METRIC_SHOULDER_TURN to atLeast(27.0, 61.0),
    )

    /** The v7 set, then the elbow minimums that followed it and the 80% set. */
    val TOPSPIN_BIG_SWING_EARLIER_DEFAULTS: Map<String, List<ClosedRange<Double>>> =
        FOREHAND_PROTOCOL_BANDS_V7.mapValues { (key, band) ->
            listOf(band) + when (key) {
                DrillMetrics.METRIC_ELBOW_WINDUP -> atLeast(130.0, 138.0)
                DrillMetrics.METRIC_ELBOW_WORK -> atLeast(50.0, 58.0)
                DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D -> listOf(71.0..79.0)
                DrillMetrics.METRIC_TORSO_LEAN -> listOf(34.0..41.0)
                else -> emptyList()
            }
        }

    val DRIVE_LOW_ARM_EARLIER_DEFAULTS: Map<String, List<ClosedRange<Double>>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to listOf(54.0..73.0),
        DrillMetrics.METRIC_KNEE_BEND to listOf(123.0..134.0, 121.0..138.0, 124.0..135.0),
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to listOf(98.0..113.0, 101.0..108.0),
        DrillMetrics.METRIC_TORSO_LEAN to listOf(8.0..29.0),
        DrillMetrics.METRIC_ELBOW_WINDUP to atLeast(153.0, 145.0),
        DrillMetrics.METRIC_ELBOW_WORK to atLeast(50.0, 40.0),
        DrillMetrics.METRIC_SHOULDER_TURN to atLeast(17.0),
    )

    val DRIVE_HIGH_ARM_EARLIER_DEFAULTS: Map<String, List<ClosedRange<Double>>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to listOf(81.0..99.0, 80.0..101.0, 86.0..92.0),
        DrillMetrics.METRIC_KNEE_BEND to listOf(109.0..122.0, 104.0..123.0, 112.0..119.0),
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to listOf(104.0..118.0, 107.0..114.0),
        DrillMetrics.METRIC_TORSO_LEAN to listOf(14.0..21.0),
        DrillMetrics.METRIC_ELBOW_WINDUP to atLeast(156.0, 164.0),
        DrillMetrics.METRIC_ELBOW_WORK to atLeast(43.0, 53.0),
        DrillMetrics.METRIC_SHOULDER_TURN to atLeast(35.0, 52.0),
    )

    private fun atLeast(vararg minimums: Double): List<ClosedRange<Double>> =
        minimums.map { it..Double.POSITIVE_INFINITY }

    /** Production default bands (seeding + standard-mode fallback). */
    fun protocolDefaultBands(): Map<String, ClosedRange<Double>> = FOREHAND_TOPSPIN_LOW_STANCE_BANDS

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
     * recognises). `mean ± 2σ` per metric (rounded to 2 decimals — enough resolution for `shoulder_turn`/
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
