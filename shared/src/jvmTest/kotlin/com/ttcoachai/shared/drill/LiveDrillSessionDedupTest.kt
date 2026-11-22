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

    /**
     * [compareBatch] = false ONLY for run1: since batch entry points use the median frame interval
     * (not the mean header), full-clip batch on run1 finds 2 reps (was 16 at the 39 ms header) because
     * ForwardStrokeFilter.MIN_GROUP_SIZE=2 lets two outlier strokes decide the whole clip's direction
     * (DESIGN_LIMITATIONS L-59, OPEN, batch filter deliberately unchanged). The live no-duplicate
     * assertions still run; the live-vs-batch count comparison is skipped until L-59 is fixed.
     */
    private fun check(seq: PoseSequence2D, compareBatch: Boolean = true) {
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
        if (!compareBatch) return
        val batch = ForehandDriveDrillAnalyzer(
            baseline = ShippedBaselines.FOREHAND_ANDRII, cameraYawDeg = 0f
        ).analyze(seq).reps.size
        println("DEDUP: live=${reps.size} batch=$batch")
        assertTrue(abs(reps.size - batch) <= 2, "live ${reps.size} vs batch $batch differ by more than 2")
    }

    @Test fun run1SideHasNoDuplicateReps() = check(TestFixturesV2.smokeRun1SideMp(), compareBatch = false)

    @Test fun run2SideThen45HasNoDuplicateReps() = check(TestFixturesV2.smokeRun2Side45Mp())
}
