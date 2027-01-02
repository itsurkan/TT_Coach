package com.ttcoachai.util

import org.junit.Assert.assertEquals
import org.junit.Test

class DrillReferenceResolverTest {

    private val parsed = mapOf("knee_bend" to 100.0..140.0)
    private val shippedDefaults = mapOf(
        "elbow_angle" to 30.0..70.0,
        "knee_bend" to 120.0..160.0
    )

    private fun resolve(present: Boolean, bands: Map<String, ClosedRange<Double>>, profile: String?) =
        DrillReferenceResolver.resolveDrillSetup(present, bands, profile, shippedDefaults, "whole_stroke")

    @Test
    fun missingRowGetsDefaultBandsTogetherWithTheirProfile() {
        assertEquals(DrillReferenceResolver.DrillSetup(shippedDefaults, "whole_stroke"), resolve(false, parsed, null))
    }

    @Test
    fun existingRowKeepsItsBandsAndProfile() {
        assertEquals(DrillReferenceResolver.DrillSetup(parsed, "general"), resolve(true, parsed, "general"))
        assertEquals(DrillReferenceResolver.DrillSetup(parsed, null), resolve(true, parsed, null))
    }

    @Test
    fun emptyParsedBandsStaySilentWhenExtraPresent() {
        assertEquals(emptyMap<String, ClosedRange<Double>>(), resolve(true, emptyMap(), null).metricBands)
    }

    @Test
    fun builtInDefaultsCarryTheOpenShoulderTurnMinimumAndThePooledOnesNone() {
        for ((id, minimum) in listOf(
            "custom_seed_forehand_general" to 59.0,
            "custom_seed_forehand_topspin_short_swing" to 38.0,
            "custom_seed_forehand_topspin_big_swing" to 51.0,
            "custom_seed_forehand_drive_low" to 32.0,
            "custom_seed_forehand_drive_high" to 51.0,
        )) {
            assertEquals(
                id,
                minimum..Double.POSITIVE_INFINITY,
                DrillReferenceResolver.defaultBandsFor(id)["shoulder_turn"]
            )
        }
        assertEquals(null, DrillReferenceResolver.defaultBandsFor(null)["shoulder_turn"])
    }

    @Test
    fun missingSeededRowGetsItsOwnBandsAnythingElseThePooledDriveBands() {
        val shipped = com.ttcoachai.shared.drill.ShippedBaselines
        for ((id, bands) in listOf(
            "custom_seed_forehand_general" to shipped.protocolDefaultBands(),
            "custom_seed_forehand_drive_low" to shipped.FOREHAND_DRIVE_LOW_ARM_BANDS,
            "custom_seed_forehand_drive_high" to shipped.FOREHAND_DRIVE_HIGH_ARM_BANDS,
            "custom_seed_forehand_topspin_big_swing" to shipped.FOREHAND_TOPSPIN_BIG_SWING_BANDS,
            "custom_seed_forehand_topspin_short_swing" to shipped.FOREHAND_TOPSPIN_SHORT_SWING_BANDS,
        )) {
            assertEquals(id, bands, DrillReferenceResolver.defaultBandsFor(id))
        }
        for (id in listOf("custom_seed_forehand_drive", "custom_1700000000", "forehand_drive", null)) {
            assertEquals(id, shipped.FOREHAND_DRIVE_BANDS, DrillReferenceResolver.defaultBandsFor(id))
        }
    }
}
