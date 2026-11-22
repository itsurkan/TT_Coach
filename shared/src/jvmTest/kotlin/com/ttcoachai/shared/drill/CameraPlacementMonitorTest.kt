package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraPlacementMonitorTest {

    private class Trace(val ts: Long, val state: PlacementState, val p20: Float?)

    private fun run(seq: PoseSequence2D): List<Trace> {
        val m = CameraPlacementMonitor(seq.videoWidth.toFloat() / seq.videoHeight)
        return seq.frames.map { f -> Trace(f.timestampMs, m.onFrame(f.keypoints, f.timestampMs), m.lastP20Deg) }
    }

    private fun range(t: List<Trace>) =
        t.mapNotNull { it.p20 }.let { if (it.isEmpty()) "n/a" else "%.1f..%.1f".format(it.min(), it.max()) }

    @Test fun run1StaysSideOn() {
        val t = run(TestFixturesV2.smokeRun1SideMp())
        val endTs = t.last().ts
        val body = t.filter { it.state != PlacementState.UNKNOWN || it.p20 != null }
            .filter { it.ts <= endTs - 1000 }
        val sideOn = body.count { it.state == PlacementState.SIDE_ON }
        println("run1 window-p20 range (excl last 1s): ${range(t.filter { it.ts <= endTs - 1000 })}; " +
            "SIDE_ON ${sideOn}/${body.size}; full-run range ${range(t)}")
        assertTrue(sideOn >= body.size * 0.95, "SIDE_ON $sideOn / ${body.size}")
    }

    @Test fun run2FlipsToNotSideOnAfterTurn() {
        val t = run(TestFixturesV2.smokeRun2Side45Mp())
        val turnTs = 1484610300L
        val before = t.filter { it.ts < turnTs && it.p20 != null }
        val flip = t.firstOrNull { it.ts >= turnTs && it.state == PlacementState.NOT_SIDE_ON }
        println("run2 before-turn p20 range: ${range(before)}; after-turn range: ${range(t.filter { it.ts >= turnTs })}; " +
            "flip ts=${flip?.ts} (turn+${flip?.let { it.ts - turnTs }} ms)")
        assertTrue(before.count { it.state == PlacementState.SIDE_ON } >= before.size * 0.95)
        assertTrue(flip != null && flip.ts - turnTs <= 3000, "flip within 3s of turn: ${flip?.ts}")
        assertTrue(t.filter { it.ts >= flip!!.ts }.all { it.state == PlacementState.NOT_SIDE_ON }, "stays NOT_SIDE_ON")
    }
}
