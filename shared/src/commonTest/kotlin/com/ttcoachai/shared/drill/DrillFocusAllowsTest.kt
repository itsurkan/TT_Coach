package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DrillFocusAllowsTest {

    @Test fun emptyFocusAllowsEverything() {
        for (key in DrillMetrics.ALL_KEYS + DrillMetrics.HAND_HEIGHT_KEYS) {
            assertTrue(DrillFocus.allows(key, emptySet()), key)
        }
    }

    @Test fun handHeightsBelongToTheArm() {
        for (key in DrillMetrics.HAND_HEIGHT_KEYS) {
            assertTrue(DrillFocus.allows(key, setOf(DrillFocus.ARM)))
            assertFalse(DrillFocus.allows(key, setOf(DrillFocus.LEGS, DrillFocus.CORE)))
        }
    }

    @Test fun otherKeysFollowTheFocusTable() {
        assertTrue(DrillFocus.allows(DrillMetrics.METRIC_TORSO_LEAN, setOf(DrillFocus.CORE)))
        assertFalse(DrillFocus.allows(DrillMetrics.METRIC_TORSO_LEAN, setOf(DrillFocus.ARM)))
        assertTrue(DrillFocus.allows(DrillMetrics.METRIC_ELBOW_WINDUP, setOf(DrillFocus.ARM)))
    }

    private val normKeys = setOf(DrillMetrics.METRIC_KNEE_BEND)

    @Test fun aMetricWithoutANormMayNotCue() {
        assertFalse(DrillFocus.mayCue(DrillMetrics.METRIC_TORSO_LEAN, emptySet(), normKeys))
        assertTrue(DrillFocus.mayCue(DrillMetrics.METRIC_KNEE_BEND, emptySet(), normKeys))
    }

    @Test fun handHeightsNeedNoNorm() {
        for (key in DrillMetrics.HAND_HEIGHT_KEYS) {
            assertTrue(DrillFocus.mayCue(key, emptySet(), emptySet()), key)
        }
    }

    @Test fun focusStillRefuses() {
        assertFalse(DrillFocus.mayCue(DrillMetrics.METRIC_KNEE_BEND, setOf(DrillFocus.ARM), normKeys))
        for (key in DrillMetrics.HAND_HEIGHT_KEYS) {
            assertFalse(DrillFocus.mayCue(key, setOf(DrillFocus.LEGS), normKeys), key)
        }
    }
}
