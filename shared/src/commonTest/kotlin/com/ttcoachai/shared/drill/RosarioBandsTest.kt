package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertTrue

class RosarioBandsTest {
    private val bands = ShippedBaselines.FOREHAND_ROSARIO_BANDS

    @Test fun everyKeyIsACoachingMetric() {
        assertTrue(bands.isNotEmpty())
        for (key in bands.keys) assertTrue(key in DrillMetrics.ALL_KEYS, key)
    }

    @Test fun lowerOnlyKeysAreOpenMax() {
        for (key in CueSidePolicy.LOWER_ONLY) assertTrue(bands.getValue(key).endInclusive.isInfinite(), key)
    }
}
