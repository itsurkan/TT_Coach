package com.ttcoachai.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandednessPolicyTest {
    @Test fun settingMapsToHandedness() {
        assertEquals(Handedness.RIGHT, Handedness.fromPlayingHandRight(true))
        assertEquals(Handedness.LEFT, Handedness.fromPlayingHandRight(false))
    }

    @Test fun baselineStringRoundTripsAndLegacyIsRight() {
        assertEquals(Handedness.RIGHT, Handedness.fromBaselineString("right"))
        assertEquals(Handedness.LEFT, Handedness.fromBaselineString("left"))
        assertEquals(Handedness.LEFT, Handedness.fromBaselineString(" LEFT "))
        assertEquals(Handedness.RIGHT, Handedness.fromBaselineString(null))
        assertEquals(Handedness.RIGHT, Handedness.fromBaselineString(""))
        assertEquals(Handedness.RIGHT, Handedness.fromBaselineString("ambidextrous"))
    }

    @Test fun baselineGate() {
        assertTrue(Handedness.baselineMatches("right", Handedness.RIGHT))
        assertTrue(Handedness.baselineMatches("left", Handedness.LEFT))
        assertFalse(Handedness.baselineMatches("right", Handedness.LEFT))
        assertFalse(Handedness.baselineMatches("left", Handedness.RIGHT))
        // legacy rows (all right-handed)
        assertTrue(Handedness.baselineMatches(null, Handedness.RIGHT))
        assertFalse(Handedness.baselineMatches(null, Handedness.LEFT))
        assertTrue(Handedness.baselineMatches("garbage", Handedness.RIGHT))
        assertFalse(Handedness.baselineMatches("garbage", Handedness.LEFT))
    }
}
