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
}
