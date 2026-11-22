package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke 2026-11-22: live path must NOT pin yaw (pinning 0f disabled the placement gate).
 * Uses the production default (cameraYawDeg omitted => null => per-rep CameraAngleEstimator).
 */
class LivePlacementGateTest {

    private val turnTs = 1484610300L

    @Test fun run2SideOnRepsPassAnd45DegRepsAreGatedSilent() {
        val reps = replayLive(TestFixturesV2.smokeRun2Side45Mp(), null, useDefaultYaw = true)
        for (r in reps) println("PLACEMENT run2: atMs=${r.atMs} peakMs=${r.peakMs} placementOk=${r.placementOk} cues=${r.cueCount}")
        // The yaw estimate is a p20 over lookback+stroke, so the first rep right after the turn
        // (peak ~1.1s later, lookback still mostly side-on) legitimately still passes: allow
        // a 1.5s transition margin before requiring the gate to be closed.
        val before = reps.filter { it.peakMs < turnTs }
        val after = reps.filter { it.peakMs >= turnTs + 1500 }
        assertTrue(before.isNotEmpty(), "no side-on reps before the turn")
        assertTrue(after.isNotEmpty(), "no reps detected after the turn")
        assertTrue(before.all { it.placementOk }, "side-on rep flagged bad placement")
        assertTrue(after.none { it.placementOk }, "45deg rep passed placement gate")
        assertTrue(after.all { it.cueCount == 0 }, "gated rep produced cues")
    }

    @Test fun run1SideOnMostlyPlacementOk() {
        val reps = replayLive(TestFixturesV2.smokeRun1SideMp(), null, useDefaultYaw = true)
        assertTrue(reps.isNotEmpty())
        val ok = reps.count { it.placementOk }
        assertTrue(ok >= reps.size * 0.9, "only $ok/${reps.size} placementOk")
    }

    @Test fun pinnedZeroYawDisablesGate_documentsTheBug() {
        val reps = replayLive(TestFixturesV2.smokeRun2Side45Mp(), 0f)
        assertEquals(reps.size, reps.count { it.placementOk })
    }
}
