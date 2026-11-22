package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.analysis.FrameInterval
import com.ttcoachai.shared.drill.movements.ForehandDriveGeneral
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 2026-11-22b device sessions S1/S2: the reps a [LiveDrillSession] emits while the stream is
 * replayed frame by frame must be the same reps the full-clip batch pipeline finds (run at the
 * MEDIAN frame interval, as live does). Pins the session-level forward-direction vote, the
 * session-level banding and the emit-after-end-margin fix.
 */
class LiveBatchRepParityTest {

    private companion object { const val FOLLOW_TOL_DEG = 3.5 }

    private data class Parity(
        val liveOnly: Int, val batchOnly: Int, val matched: Int,
        val followErrs: List<Double>, val latencyMs: List<Long>, val liveCount: Int, val batchCount: Int
    )

    private fun mirror(seq: PoseSequence2D): PoseSequence2D {
        fun swap(i: Int) = if (i == 0) 0 else if (i % 2 == 1) i + 1 else i - 1
        return seq.copy(frames = seq.frames.map { f ->
            if (f.keypoints.isEmpty()) f else f.copy(keypoints = List(f.keypoints.size) { i ->
                val k = f.keypoints[swap(i)]
                Keypoint2D(1f - k.x, k.y, k.score)
            })
        })
    }

    private fun compare(seq: PoseSequence2D, hand: Handedness): Parity {
        val aspect = seq.aspectRatio
        val bands = ShippedBaselines.protocolDefaultBands()
        val baseline = BandBaselineSynthesizer.fromBands(bands)
        val session = LiveDrillSession(
            baseline = baseline, aspectRatio = aspect, rules = emptyList(), handedness = hand,
            hipTravelMaxTorso = ForehandDriveGeneral.MOVEMENT_TOLERANT_HIP_TRAVEL, metricBands = bands
        )
        class Live(val ev: RepEvent, val emitTs: Long)
        val live = mutableListOf<Live>()
        var now = 0L
        session.onRep = { live += Live(it, now) }
        for (f in seq.frames) { now = f.timestampMs; session.onFrame(f.keypoints, f.timestampMs) }

        val frames = seq.frames
        val medSeq = seq.copy(intervalMs = FrameInterval.median(frames))
        val batch = MovementRepPipeline(ForehandDriveGeneral.DEFINITION).detectReps(medSeq, hand)
        val used = mutableSetOf<Int>()
        var batchOnly = 0
        val errs = mutableListOf<Double>()
        val lat = mutableListOf<Long>()
        for (b in batch) {
            val bs = frames[b.startFrame].timestampMs; val be = frames[b.endFrame].timestampMs
            val bp = frames[b.peakFrame].timestampMs
            val best = live.indices.filter { it !in used && live[it].ev.startMs <= be && live[it].ev.atMs >= bs }
                .minByOrNull { abs(live[it].ev.peakMs - bp) }
            if (best == null) { batchOnly++; continue }
            used += best
            val bm = DrillRepProcessor.computeRep(
                frames, b, aspect, medSeq.intervalMs, hand, baseline, emptyList(), null,
                DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG
            ).metrics
            val key = DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D
            val lm = live[best].ev.metrics[key]; val bv = bm[key]
            if (lm != null && bv != null) errs += abs(lm - bv)
        }
        for (l in live) lat += l.emitTs - l.ev.atMs
        val liveOnly = live.size - used.size
        println("PARITY hand=$hand frames=${frames.size} live=${live.size} batch=${batch.size} " +
            "liveOnly=$liveOnly batchOnly=$batchOnly matched=${used.size} " +
            "followErr max=${errs.maxOrNull()} median=${errs.sorted().getOrNull(errs.size / 2)} " +
            "latencyFromEndMs median=${lat.sorted().getOrNull(lat.size / 2)} max=${lat.maxOrNull()}")
        return Parity(liveOnly, batchOnly, used.size, errs, lat, live.size, batch.size)
    }

    /**
     * [maxMismatch] live-only / batch-only reps allowed. Follow-through is sampled at the stroke
     * END: when the NEXT stroke's peak is not yet visible 300 ms after the end, the valley clamp
     * (end := min speed between the two peaks) cannot be applied, so an isolated stroke can end
     * up to ~1 s earlier live than in the full-clip batch (S1 peak 19.13: end -1100 ms, 3.3 deg).
     * Waiting for the next peak would cost up to ~1 s latency on every rep, so [FOLLOW_TOL_DEG]
     * is 3.5 and the median is asserted tight separately.
     */
    private fun check(seq: PoseSequence2D, maxMismatch: Int = 0) {
        val p = compare(seq, Handedness.RIGHT)
        assertTrue(p.liveOnly <= maxMismatch, "live-only reps: ${p.liveOnly}")
        assertTrue(p.batchOnly <= maxMismatch, "batch-only reps: ${p.batchOnly}")
        assertTrue(p.followErrs.all { it <= FOLLOW_TOL_DEG }, "follow-through live-vs-batch error > $FOLLOW_TOL_DEG deg: ${p.followErrs.maxOrNull()}")
        assertTrue(p.followErrs.count { it > 3.0 } <= 1, "more than one rep beyond 3 deg: ${p.followErrs.sortedDescending().take(3)}")
        assertTrue(p.followErrs.sorted()[p.followErrs.size / 2] <= 0.5, "median follow-through error > 0.5 deg")
        assertTrue(p.latencyMs.max() <= 1500L, "a rep was emitted ${p.latencyMs.max()} ms after its end")
    }

    /** One allowed live-only rep: the 7.00 swing (dx -0.007, a recovery swing) is emitted at 7.9 s, before the
     *  session tally has [LiveSessionRepEvidence.MIN_SESSION_GROUP] stroke-like strokes per direction (edge of
     *  session: the window vote + noisy head-facing fallback still decide there, by design). */
    @Test fun s1LiveRepsMatchBatch() = check(TestFixturesV2.smokeBS1Mp(), maxMismatch = 1)

    /** One allowed live-only rep: the very first stroke (speed 1.0 vs ~5 for real strokes) is emitted
     *  before session banding has 4 forward strokes to band against (edge of session, by design). */
    @Test fun s2LiveRepsMatchBatch() = check(TestFixturesV2.smokeBS2Mp(), maxMismatch = 1)

    @Test fun leftHandedMirrorOfS1GivesSameRepCount() {
        val s1 = TestFixturesV2.smokeBS1Mp()
        val right = compare(s1, Handedness.RIGHT)
        val left = compare(mirror(s1), Handedness.LEFT)
        assertEquals(right.liveCount, left.liveCount, "mirrored left-handed live rep count")
        assertEquals(right.batchCount, left.batchCount, "mirrored left-handed batch rep count")
    }

    @Test fun resetThenReplayGivesIdenticalReps() {
        val seq = TestFixturesV2.smokeBS1Mp()
        val bands = ShippedBaselines.protocolDefaultBands()
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands), aspectRatio = seq.aspectRatio, rules = emptyList(),
            hipTravelMaxTorso = ForehandDriveGeneral.MOVEMENT_TOLERANT_HIP_TRAVEL, metricBands = bands
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        val first = reps.map { it.peakMs to it.atMs }
        reps.clear()
        session.reset()
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        assertEquals(first, reps.map { it.peakMs to it.atMs }, "reps after reset() must equal a fresh session's")
    }
}
