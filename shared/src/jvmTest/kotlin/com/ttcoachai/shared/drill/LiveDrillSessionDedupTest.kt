package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Regression for the 2026-11-22 smoke-test bug: peak-timestamp dedup re-emitted strokes
 * after buffer trim() clipped their start and the detector re-found a shifted peak.
 * Replays real device streams frame-by-frame through [LiveDrillSession] (standard/Andrii mode).
 */
class LiveDrillSessionDedupTest {

    private fun replay(seq: PoseSequence2D): List<RepEvent> {
        val session = LiveDrillSession(
            baseline = ShippedBaselines.FOREHAND_ANDRII,
            aspectRatio = seq.videoWidth.toFloat() / seq.videoHeight,
            rules = emptyList(),
            cameraYawDeg = 0f,
            metricBands = ShippedBaselines.defaultBands()
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        return reps
    }

    private fun check(seq: PoseSequence2D, maxUndercount: Int) {
        val reps = replay(seq)
        val atMs = reps.map { it.atMs }
        println("DEDUP: emitted=${reps.size} unique=${atMs.toSet().size}")
        assertEquals(atMs.size, atMs.toSet().size, "duplicate atMs emitted")
        for (i in 1 until reps.size) {
            assertTrue(reps[i].atMs > reps[i - 1].atMs, "atMs not strictly increasing at $i")
            assertTrue(
                reps[i].startMs > reps[i - 1].atMs,
                "rep $i [${reps[i].startMs}..${reps[i].atMs}] overlaps previous ending ${reps[i - 1].atMs}"
            )
        }
        val batch = ForehandDriveDrillAnalyzer(
            baseline = ShippedBaselines.FOREHAND_ANDRII, cameraYawDeg = 0f
        ).analyze(seq).reps.size
        println("DEDUP: live=${reps.size} batch=$batch")
        // Over-count was the bug: live must never exceed batch by more than edge effects.
        assertTrue(reps.size <= batch + 2, "live ${reps.size} over-counts batch $batch")
        // Under-count is NOT duplication: live detects on a partial 4 s buffer, so stroke
        // boundaries are fuzzier than batch (adjacent strokes merge / start before the previous
        // end and are dropped by the no-overlap rule). Tolerance = tightest that holds per fixture.
        assertTrue(batch - reps.size <= maxUndercount, "live ${reps.size} under-counts batch $batch by more than $maxUndercount")
    }

    @Test fun run1SideHasNoDuplicateOrOverlappingReps() = check(TestFixturesV2.smokeRun1SideMp(), maxUndercount = 3)

    @Test fun run2SideThen45HasNoDuplicateOrOverlappingReps() = check(TestFixturesV2.smokeRun2Side45Mp(), maxUndercount = 10)
}
