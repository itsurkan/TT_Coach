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
}
