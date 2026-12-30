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
}
