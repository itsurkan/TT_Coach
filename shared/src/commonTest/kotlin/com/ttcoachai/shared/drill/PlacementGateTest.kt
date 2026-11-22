package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals

class PlacementGateTest {
    private val side = PlacementState.SIDE_ON

    @Test fun waitsUntilSideOnHeld1500ms() {
        val g = PlacementGate()
        assertEquals(GateState.WAITING, g.update(side, 1000))
        assertEquals(GateState.WAITING, g.update(side, 2499))
        assertEquals(GateState.STARTED, g.update(side, 2500))
    }

    @Test fun notSideOnBlipResetsClock() {
        val g = PlacementGate()
        g.update(side, 0)
        g.update(PlacementState.NOT_SIDE_ON, 1000)
        assertEquals(GateState.WAITING, g.update(side, 1100))
        assertEquals(GateState.WAITING, g.update(side, 2599))
        assertEquals(GateState.STARTED, g.update(side, 2600))
    }

    @Test fun unknownAlsoResetsClock() {
        val g = PlacementGate()
        g.update(side, 0)
        g.update(PlacementState.UNKNOWN, 1000)
        assertEquals(GateState.WAITING, g.update(side, 1200))
        assertEquals(GateState.WAITING, g.update(side, 2000))
    }

    @Test fun bypassStartsImmediately() {
        val g = PlacementGate()
        g.bypass()
        assertEquals(GateState.STARTED, g.update(PlacementState.NOT_SIDE_ON, 0))
        assertEquals(GateState.STARTED, g.state)
    }

    @Test fun neverReturnsToWaiting() {
        val g = PlacementGate()
        g.update(side, 0); g.update(side, 1500)
        assertEquals(GateState.STARTED, g.update(PlacementState.NOT_SIDE_ON, 2000))
    }
}
