package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.FrameInterval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LiveSessionRepEvidenceTest {

    private fun feed(e: LiveSessionRepEvidence, sign: Float, speeds: List<Float>, startMs: Long) {
        speeds.forEachIndexed { i, sp -> e.recordDirection(startMs + i * 1000L, sign * 0.1f, sp) }
    }

    @Test fun votesForTheDominantGroupWhateverItsSign() {
        for (sign in listOf(1f, -1f)) {
            val e = LiveSessionRepEvidence()
            feed(e, sign, listOf(8f, 8f, 8f, 8f), 0)
            feed(e, -sign, listOf(5f, 5f, 5f, 5f), 100_000)
            assertEquals(sign, e.facing()?.facing, "dominant dx sign $sign must win")
        }
    }

    @Test fun ambiguousSessionFallsBackToHeadFacing() {
        val e = LiveSessionRepEvidence()
        feed(e, 1f, listOf(6f, 6.1f, 5.9f), 0)
        feed(e, -1f, listOf(6.2f, 6f, 5.8f), 100_000)
        val f = assertNotNull(e.facing(), "enough evidence: session decides (ambiguous = head fallback)")
        assertNull(f.facing)
    }

    @Test fun slowJunkDoesNotVote() {
        val e = LiveSessionRepEvidence()
        feed(e, 1f, listOf(1.5f, 2.8f, 6f, 6f, 6.1f), 0) // two slow junk strokes must not drag the + median
        feed(e, -1f, listOf(6.1f, 5.9f, 6.0f), 100_000)
        val f = assertNotNull(e.facing())
        assertNull(f.facing)
    }

    @Test fun strongLockSurvivesAmbiguityAndFlipsOnStrongContraryEvidence() {
        val e = LiveSessionRepEvidence()
        feed(e, 1f, listOf(9f, 9f, 9f), 0)
        feed(e, -1f, listOf(5f, 5f, 5f), 100_000)
        assertEquals(1f, e.facing()?.facing)
        feed(e, -1f, List(8) { 9.5f }, 200_000) // neg median rises to parity: plain vote ambiguous, lock held
        assertEquals(1f, e.facing()?.facing)
        feed(e, -1f, List(12) { 14f }, 300_000) // overwhelming contrary evidence
        assertEquals(-1f, e.facing()?.facing)
    }

    @Test fun redetectionWithinDedupWindowReplacesInsteadOfDoubleCounting() {
        val e = LiveSessionRepEvidence()
        e.recordDirection(1000, 0.1f, 5f)
        e.recordDirection(1000 + LiveSessionRepEvidence.DEDUP_PEAK_MS - 1, -0.1f, 5f)
        feed(e, 1f, listOf(9f, 9f), 50_000)
        // only 1 stroke in the neg group: not enough session evidence -> caller keeps the window vote
        assertNull(e.facing())
    }

    @Test fun bandReferenceNeedsFourForwardStrokes() {
        val e = LiveSessionRepEvidence()
        repeat(3) { e.recordForward(it * 1000L, 6f) }
        assertNull(e.bandReference())
        e.recordForward(10_000, 6f)
        assertEquals(6f, assertNotNull(e.bandReference()).medianPeakSpeed)
    }

    @Test fun frameIntervalMedianIgnoresDroppedFrameGaps() {
        assertEquals(34L, FrameInterval.medianOfDeltas(listOf(33, 34, 34, 34, 167, 34, 67, 34, 34)))
        assertEquals(FrameInterval.DEFAULT_MS, FrameInterval.medianOfDeltas(emptyList()))
    }

    // ---- vertical-rise vote (primary signal) ----

    /** Records one stroke per entry with a rise that makes it vote [facing] (+1/-1) regardless of dx sign. */
    private fun feedVotes(e: LiveSessionRepEvidence, facing: Float, count: Int, startMs: Long, speed: Float = 6f) {
        // Alternate drive-like (dx = facing, rising) and recovery-like (dx = -facing, falling): both vote `facing`.
        repeat(count) { i ->
            val drive = i % 2 == 0
            val dx = if (drive) facing * 0.1f else -facing * 0.1f
            val rise = if (drive) 0.5f else -0.5f
            e.recordDirection(startMs + i * 1000L, dx, speed, rise)
        }
    }

    @Test fun verticalVotesDecideEvenWhenSpeedsContradict() {
        val e = LiveSessionRepEvidence()
        // drives (dx +, rising) are slower than recoveries (dx -, falling): speed vote says -1, vertical says +1
        repeat(4) { e.recordDirection(it * 2000L, 0.1f, 5f, 0.5f); e.recordDirection(it * 2000L + 1000, -0.1f, 7f, -0.5f) }
        assertEquals(1f, e.facing()?.facing)
    }

    @Test fun undecidedVerticalFallsBackToSpeedVoteUnchanged() {
        val e = LiveSessionRepEvidence()
        feed(e, 1f, listOf(8f, 8f, 8f, 8f), 0) // rise omitted = no vertical evidence
        feed(e, -1f, listOf(5f, 5f, 5f, 5f), 100_000)
        assertEquals(1f, e.facing()?.facing)
    }

    @Test fun tooFewVerticalVotesDoNotDecide() {
        val e = LiveSessionRepEvidence()
        feedVotes(e, 1f, ForwardStrokeFilter.MIN_DECISIVE_VOTES - 1, 0)
        assertNull(e.facing(), "fewer than MIN_DECISIVE_VOTES votes and no speed evidence")
    }

    @Test fun wrongEarlyDecisionRecoversAsGenuineStrokesAccumulate() {
        val e = LiveSessionRepEvidence()
        feedVotes(e, -1f, 4, 0) // misleading opening strokes: all vote -1
        assertEquals(-1f, e.facing()?.facing, "early (wrong) decision")
        feedVotes(e, 1f, 3, 100_000) // 3 vs 4: not enough to flip
        assertEquals(-1f, e.facing()?.facing, "holds inside the hysteresis band")
        feedVotes(e, 1f, 7, 200_000) // 10 vs 4 = 71% for +1 (>= FLIP_SHARE)
        assertEquals(1f, e.facing()?.facing, "recovers once the session tally clearly favours the other direction")
    }

    @Test fun decisionDoesNotWobbleInsideTheBand() {
        val e = LiveSessionRepEvidence()
        feedVotes(e, 1f, 8, 0)
        assertEquals(1f, e.facing()?.facing)
        feedVotes(e, -1f, 6, 100_000) // 8 vs 6: share for +1 is 57%, no flip, no drop to undecided
        assertEquals(1f, e.facing()?.facing)
    }

    @Test fun resetClearsTheVerticalDecision() {
        val e = LiveSessionRepEvidence()
        feedVotes(e, 1f, 6, 0)
        assertEquals(1f, e.facing()?.facing)
        e.reset()
        assertNull(e.facing())
    }
}
