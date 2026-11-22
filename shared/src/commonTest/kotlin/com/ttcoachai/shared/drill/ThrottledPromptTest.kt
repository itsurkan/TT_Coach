package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThrottledPromptTest {
    @Test fun firesFirstThenThrottles() {
        val p = ThrottledPrompt(minIntervalMs = 8000)
        assertTrue(p.shouldFire(0))
        assertFalse(p.shouldFire(7999))
        assertTrue(p.shouldFire(8000))
        assertFalse(p.shouldFire(15999))
    }

    @Test fun resetAllowsImmediateFire() {
        val p = ThrottledPrompt()
        assertTrue(p.shouldFire(1000))
        assertFalse(p.shouldFire(1001))
        p.reset()
        assertTrue(p.shouldFire(1002))
    }

    @Test fun defaultIntervalIs8000() {
        val p = ThrottledPrompt()
        assertTrue(p.shouldFire(0))
        assertFalse(p.shouldFire(7999))
        assertTrue(p.shouldFire(8000))
    }
}
