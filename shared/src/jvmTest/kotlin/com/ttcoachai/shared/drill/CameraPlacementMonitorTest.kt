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
        // Trailing no-person frames can shrink the valid-frame span below readiness -> UNKNOWN
        // (a lost verdict, fine); what must never happen is a return to SIDE_ON.
        val bad = t.filter { it.ts >= flip!!.ts && it.state == PlacementState.SIDE_ON }
        println("run2 SIDE_ON after flip: ${bad.size}")
        assertTrue(bad.isEmpty(), "never returns to SIDE_ON")
    }

    private fun feed(frames: List<com.ttcoachai.shared.models.PoseFrame2D>, seq: PoseSequence2D): PlacementState {
        val m = CameraPlacementMonitor(seq.videoWidth.toFloat() / seq.videoHeight)
        var last = PlacementState.UNKNOWN
        frames.forEach { last = m.onFrame(it.keypoints, it.timestampMs) }
        return last
    }

    /** Person-detected frames resampled to >= [everyMs] spacing, then the longest stretch whose
     *  consecutive samples are <= 600 ms apart (a steady ~4 fps feed), at most [count] frames. */
    private fun thin(seq: PoseSequence2D, everyMs: Long, count: Int): List<com.ttcoachai.shared.models.PoseFrame2D> {
        val sampled = ArrayList<com.ttcoachai.shared.models.PoseFrame2D>()
        for (f in seq.frames.filter { it.keypoints.isNotEmpty() }) {
            if (sampled.isEmpty() || f.timestampMs - sampled.last().timestampMs >= everyMs) sampled.add(f)
        }
        val runs = ArrayList<MutableList<com.ttcoachai.shared.models.PoseFrame2D>>()
        for (f in sampled) {
            val cur = runs.lastOrNull()
            if (cur != null && f.timestampMs - cur.last().timestampMs <= 600) cur.add(f) else runs.add(mutableListOf(f))
        }
        return runs.maxByOrNull { it.size }!!.take(count)
    }

    @Test fun slowFourFpsSideOnReachesSideOn() {
        val seq = TestFixturesV2.smokeRun1SideMp()
        assertEquals(PlacementState.SIDE_ON, feed(thin(seq, 250, 40), seq))
    }

    @Test fun fewerThanEightValidFramesStaysUnknown() {
        val seq = TestFixturesV2.smokeRun1SideMp()
        assertEquals(PlacementState.UNKNOWN, feed(thin(seq, 300, 7), seq))
    }

    @Test fun denseButShortSpanStaysUnknown() {
        val seq = TestFixturesV2.smokeRun1SideMp()
        val valid = seq.frames.filter { it.keypoints.isNotEmpty() }
        val i = (0..valid.size - 12).first { valid[it + 11].timestampMs - valid[it].timestampMs < 1500 }
        val frames = valid.subList(i, i + 12)
        assertTrue(frames.last().timestampMs - frames.first().timestampMs < 1500)
        assertEquals(PlacementState.UNKNOWN, feed(frames, seq))
    }
}
