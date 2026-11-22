package com.ttcoachai.shared.drill

enum class GateState { WAITING, STARTED }

/**
 * Pure start-gate state machine: STARTED once [PlacementState.SIDE_ON] has held
 * continuously for >= [holdMs]; UNKNOWN and NOT_SIDE_ON both reset the hold clock.
 * [bypass] starts immediately. Once STARTED it never returns to WAITING (mid-session
 * placement is handled by the session's placement guard). Not thread-safe: call from one thread.
 */
class PlacementGate(private val holdMs: Long = 1500L) {
    var state: GateState = GateState.WAITING
        private set
    private var sideOnSinceMs: Long? = null

    fun update(placement: PlacementState, nowMs: Long): GateState {
        if (state == GateState.STARTED) return state
        if (placement == PlacementState.SIDE_ON) {
            val since = sideOnSinceMs ?: nowMs.also { sideOnSinceMs = it }
            if (nowMs - since >= holdMs) state = GateState.STARTED
        } else {
            sideOnSinceMs = null
        }
        return state
    }

    fun bypass() {
        state = GateState.STARTED
    }
}
