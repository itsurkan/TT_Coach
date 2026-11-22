package com.ttcoachai.shared.drill

/**
 * Minimum-interval throttle for a repeating prompt. [shouldFire] returns true (and records
 * [nowMs]) when no prompt fired yet or at least [minIntervalMs] elapsed since the last one.
 * Callers that skip an attempt for an external reason simply do not call [shouldFire], so the
 * throttle is not consumed.
 */
class ThrottledPrompt(private val minIntervalMs: Long = 8000) {
    private var lastFiredMs: Long? = null

    fun shouldFire(nowMs: Long): Boolean {
        val last = lastFiredMs
        if (last != null && nowMs - last < minIntervalMs) return false
        lastFiredMs = nowMs
        return true
    }

    fun reset() {
        lastFiredMs = null
    }
}
