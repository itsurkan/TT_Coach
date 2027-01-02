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

    /**
     * The forehand TOPSPIN norm (production default). Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE]
     * (whole-stroke sampling of `knee_bend`/`torso_lean`). The drive norms are [FOREHAND_DRIVE_LOW_ARM_BANDS]
     * and [FOREHAND_DRIVE_HIGH_ARM_BANDS]. No `stroke_speed`.
     *
     * Provenance:
     * - 85 side-view strokes of five people in five public lessons, MediaPipe-lite poses, slow motion brought
     *   to real speed, repeated clips counted once: `rWLPIFzyVkE` (a pupil, 22 strokes), `QIxLCvkzAUs` (4),
     *   `_D0FurWO_l0` from 3:11 (37), `-KqSH_FC6o8` (8), `gww_YdavlUI` at 2:40 and 4:01 (14).
     * - Left out: national-team players, strokes against backspin, strokes shown as mistakes or in pieces, and
     *   the owner's recordings.
     * - Band = mean of the five medians +- 2 * sqrt(median within-person variance (MAD) + variance between
     *   people), every person weighing the same, rounded outwards, and never beyond the lowest/highest value
     *   any of the 85 strokes showed. That last rule only changes the knee maximum (148 instead of 160) and
     *   the `elbow_work` minimum (10 instead of 6).
     * - The formula bands (lean -1..17, shoulder 61..125, finish elbow 89..137) were then widened so that the
     *   drill does not criticise its own sources (cue deadbands on): 82 of the 85 strokes get no cue (68 before),
     *   and 122 of 132 strokes of other people in topspin videos not used for the norm (111 before; several are
     *   professionals). V7 passed 0 of both. 8 of the 9 deliberate leg faults of the owner's recordings are cued.
     * - One drill, not several: the upper arm at the finish differs between people (medians 77, 81, 96, 97, 113)
     *   but one coach alone ranges from 48 to 103, and two norms split by arm height passed fewer strokes of
     *   other people (high 47%, low 19%, one norm 69%, mean over people).
     *
     * PROVISIONAL and wide: only five people, catches gross faults (rigid arm, no body turn, straight legs,
     * bent over, straight elbow at the finish). No recordings with arm mistakes, no phone run (L-64).
     */
    val FOREHAND_TOPSPIN_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to 97.0..148.0,
        DrillMetrics.METRIC_TORSO_LEAN to -1.0..23.0,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 50.0..125.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 129.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 10.0..Double.POSITIVE_INFINITY, // lower-only
        // Low end = SanityBounds floor, so a folded elbow never cues: in topspin folding is a technique, not a
        // mistake (owner's decision 2027-01-02). Only "too straight" cues.
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 20.0..137.0,
        DrillMetrics.METRIC_SHOULDER_TURN to 27.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * The v7 shipped bands: the topspin norm of ONE player, the owner. Used as the "still the old default"
     * reference for the `seeded_drills_v9` and `v11` migrations, for tests on the owner's recordings and as the base
     * of [FOREHAND_TOPSPIN_BIG_SWING_BANDS].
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
     * Norm of the built-in "Forehand Topspin, big swing" drill: one player (the owner), for practising a bigger
     * movement, not a norm for other players. Valid only with [PROTOCOL_MOVEMENT_PROFILE] (whole_stroke).
     *
     * [FOREHAND_PROTOCOL_BANDS_V7] with lower elbow minimums: its 150/70 cued 15 of the owner's own 36 strokes.
     * The minimums here follow the three own clips (the topspin formula above gives 131 and 49): 35 of 36 own
     * strokes get no cue. Movements with `elbow_work` < 10 (start or end of a recording) are not counted.
     */
    val FOREHAND_TOPSPIN_BIG_SWING_BANDS: Map<String, ClosedRange<Double>> = FOREHAND_PROTOCOL_BANDS_V7 + mapOf(
        DrillMetrics.METRIC_ELBOW_WINDUP to 130.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 50.0..Double.POSITIVE_INFINITY, // lower-only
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
     * Forehand DRIVE with the upper arm LOWER at the finish. Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE]
     * (whole-stroke sampling), like the other drive sets.
     *
     * Provenance: two public lessons filmed from the side, `GLDK9kKicGc` (9 strokes) and `EmYKJLEgSxE` (9),
     * MediaPipe-lite poses; one tracking glitch (shoulder 16-17 degrees) dropped. Band = mean of the lesson
     * means +- 2 * sqrt(mean within-lesson variance + variance between lesson means).
     * - Knee and the two elbow minimums were then widened to the drill's own videos: of ALL 23 side-view strokes
     *   of the two lessons (not only the 18 used for the formula) 22 get no cue (17 before).
     * - All 9 deliberate leg faults of the owner's recordings are outside the knee band.
     * - `shoulder_turn` (lower-only): 18 strokes of `GLDK9kKicGc` (median 40) and `EmYKJLEgSxE` (29), same formula
     *   as in [FOREHAND_PROTOCOL_BANDS_V7]. The two coaches turn very differently, so the low limit catches only
     *   strokes with almost no turn.
     * - No `stroke_speed`.
     *
     * PROVISIONAL, narrow because it is the norm of TWO people. 13 side strokes of five other lessons
     * (`GUm9rq74sFE`, `GE5fJmiCJ8w`, `Q8wQ4nRIgog`, `Kj_fK8BFTvE`, `LeTQf7oD11k`; stroke type not checked):
     * one passes this norm, 12 pass neither drive norm. No arm-mistake recordings, no phone run (L-64).
     */
    val FOREHAND_DRIVE_LOW_ARM_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 54.0..73.0,
        DrillMetrics.METRIC_KNEE_BEND to 121.0..138.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 98.0..113.0,
        DrillMetrics.METRIC_TORSO_LEAN to 8.0..29.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 145.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 40.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_SHOULDER_TURN to 17.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * Forehand DRIVE with the upper arm HIGHER at the finish. Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE].
     *
     * Provenance: one public lesson filmed from the side, `lLsepKnpWOE` (23 strokes), MediaPipe-lite poses; one
     * tracking glitch (shoulder 16-17 degrees) dropped. Band = mean +- 2 SD.
     * - Shoulder and knee were then widened to the drill's own video: 28 of 30 side-view strokes get no cue
     *   (24 before).
     * - All 9 deliberate leg faults of the owner's recordings are outside the knee band.
     * - `shoulder_turn` (lower-only): 23 strokes of three side scenes of `lLsepKnpWOE` (medians 53, 54, 51), same
     *   formula as in [FOREHAND_PROTOCOL_BANDS_V7].
     * - No `stroke_speed`.
     *
     * PROVISIONAL, narrow because it is the norm of ONE person; otherwise the limits of
     * [FOREHAND_DRIVE_LOW_ARM_BANDS] apply (L-64).
     */
    val FOREHAND_DRIVE_HIGH_ARM_BANDS: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 80.0..101.0,
        DrillMetrics.METRIC_KNEE_BEND to 104.0..123.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 104.0..118.0,
        DrillMetrics.METRIC_TORSO_LEAN to 14.0..21.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 156.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_ELBOW_WORK to 43.0..Double.POSITIVE_INFINITY, // lower-only
        DrillMetrics.METRIC_SHOULDER_TURN to 35.0..Double.POSITIVE_INFINITY, // lower-only
    )

    /**
     * The POOLED forehand drive norm of the three lessons above. No built-in drill uses it: it is only the
     * default for a drill id with no row, where the technique is unknown (e.g. an old `forehand_drive`
     * session). Valid ONLY with [PROTOCOL_MOVEMENT_PROFILE].
     *
     * Provenance: 43 strokes (10, 9, 24), every coach weighing the same, same formula as
     * [FOREHAND_DRIVE_LOW_ARM_BANDS]. It mixes two techniques, so it has NO `shoulder_angle` (the coaches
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

    // The previous defaults of the bands later fitted to the drills' own videos, changed keys only. "Still the old
    // default" reference for the `seeded_drills_v11` migration. (Big swing: [FOREHAND_PROTOCOL_BANDS_V7].)

    val TOPSPIN_BEFORE_OWN_VIDEO_FIT: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_TORSO_LEAN to -1.0..17.0,
        DrillMetrics.METRIC_SHOULDER_ANGLE to 61.0..125.0,
        DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to 89.0..137.0,
    )

    val DRIVE_LOW_ARM_BEFORE_OWN_VIDEO_FIT: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_KNEE_BEND to 123.0..134.0,
        DrillMetrics.METRIC_ELBOW_WINDUP to 153.0..Double.POSITIVE_INFINITY,
        DrillMetrics.METRIC_ELBOW_WORK to 50.0..Double.POSITIVE_INFINITY,
    )

    val DRIVE_HIGH_ARM_BEFORE_OWN_VIDEO_FIT: Map<String, ClosedRange<Double>> = mapOf(
        DrillMetrics.METRIC_SHOULDER_ANGLE to 81.0..99.0,
        DrillMetrics.METRIC_KNEE_BEND to 109.0..122.0,
    )

    /** Production default bands (seeding + standard-mode fallback). */
    fun protocolDefaultBands(): Map<String, ClosedRange<Double>> = FOREHAND_TOPSPIN_BANDS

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
