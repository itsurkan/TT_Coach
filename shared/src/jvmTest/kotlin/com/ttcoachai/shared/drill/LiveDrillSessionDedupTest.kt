package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Regression for the 2026-11-22 smoke-test bug: peak-timestamp dedup re-emitted strokes
 * after buffer trim() clipped their start and the detector re-found a shifted peak.
 * Replays real device streams frame-by-frame through [LiveDrillSession] (standard/Andrii mode).
 */
class LiveDrillSessionDedupTest {

    private fun replay(seq: PoseSequence2D): List<RepEvent> = replayLive(seq, cameraYawDeg = 0f)

    private fun check(seq: PoseSequence2D) {
        val reps = replay(seq)
        val atMs = reps.map { it.atMs }
        println("DEDUP: emitted=${reps.size} unique=${atMs.toSet().size}")
        assertEquals(atMs.size, atMs.toSet().size, "duplicate atMs emitted")
        for (i in 1 until reps.size) {
            assertTrue(reps[i].atMs > reps[i - 1].atMs, "atMs not strictly increasing at $i")
            assertTrue(
                reps[i].peakMs > reps[i - 1].atMs,
                "rep $i peak ${reps[i].peakMs} lies inside previous stroke ending ${reps[i - 1].atMs}"
            )
        }
        val batch = ForehandDriveDrillAnalyzer(
            baseline = ShippedBaselines.FOREHAND_ANDRII, cameraYawDeg = 0f
        ).analyze(seq).reps.size
        println("DEDUP: live=${reps.size} batch=$batch")
        assertTrue(abs(reps.size - batch) <= 2, "live ${reps.size} vs batch $batch differ by more than 2")
    }

    @Test fun run1SideHasNoDuplicateReps() = check(TestFixturesV2.smokeRun1SideMp())

    @Test fun run2SideThen45HasNoDuplicateReps() = check(TestFixturesV2.smokeRun2Side45Mp())
}
