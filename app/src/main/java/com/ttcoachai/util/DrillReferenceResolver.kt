package com.ttcoachai.util

import com.ttcoachai.shared.drill.ShippedBaselines

/**
 * Resolves the per-metric reference bands the RTM live path should use, given what the
 * launching intent carried (docs/superpowers/specs/2026-07-27-no-calibration-shipped-baseline-design.md
 * §5). [referenceTypeExtraPresent] is false only when the launching screen predates/doesn't
 * know about this feature (e.g. SessionReviewFragment's "Train Again", or an exercise id with
 * no backing CustomDrillEntity) — in that case [shippedDefaultBands] (with their movement profile) are used so the drill
 * trains immediately instead of silently producing zero cues. When the extra IS present,
 * [parsedBands] is used as-is: a band a player left blank in the editor legitimately means
 * "silent for this metric," not "fall back to the shipped default."
 */
object DrillReferenceResolver {
    /** Bands and the movement-profile key they are sampled with; the two only make sense together. */
    data class DrillSetup(
        val metricBands: Map<String, ClosedRange<Double>>,
        val movementProfile: String?
    )

    /**
     * Default bands for a drill id with no row behind it: a built-in drill's own set, else the pooled forehand
     * drive set (technique unknown). All are sampled with `ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE`.
     */
    fun defaultBandsFor(exerciseId: String?): Map<String, ClosedRange<Double>> = when (exerciseId) {
        SeededDrillsPolicy.SEED_GENERAL_ID -> ShippedBaselines.protocolDefaultBands()
        SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID -> ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS
        SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID -> ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS
        SeededDrillsPolicy.SEED_TOPSPIN_BIG_SWING_ID -> ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS
        SeededDrillsPolicy.SEED_TOPSPIN_SHORT_SWING_ID -> ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS
        else -> ShippedBaselines.FOREHAND_DRIVE_BANDS
    }

    fun resolveDrillSetup(
        referenceTypeExtraPresent: Boolean,
        parsedBands: Map<String, ClosedRange<Double>>,
        movementProfileExtra: String?,
        shippedDefaultBands: Map<String, ClosedRange<Double>>,
        shippedDefaultProfile: String
    ): DrillSetup =
        if (referenceTypeExtraPresent) {
            DrillSetup(parsedBands, movementProfileExtra)
        } else {
            DrillSetup(shippedDefaultBands, shippedDefaultProfile)
        }
}
