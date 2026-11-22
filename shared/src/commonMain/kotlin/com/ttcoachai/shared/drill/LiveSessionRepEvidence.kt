package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.SignalMath
import kotlin.math.abs

/**
 * Whole-session memory for [LiveDrillSession]. The live session re-runs the batch pipeline on a
 * rolling ~4 s buffer holding 4–5 strokes, which is too few for two decisions the batch makes
 * over the full clip:
 *
 *  1. **Forward direction** ([ForwardStrokeFilter]'s speed-dominance vote) — on a short window
 *     the vote flips, recovery (backward) swings get emitted and coached as reps (2026-11-22b).
 *  2. **Banding** ([RepFilter]) — needs >= [RepFilter.MIN_STROKES_TO_FILTER] strokes, so it is
 *     silently off on short buffers.
 *
 * This accumulator keeps one observation per stroke ever seen (deduplicated across buffer
 * re-detections: an observation whose peak lies within [DEDUP_PEAK_MS] of a stored one replaces
 * it) and feeds the SAME vote ([ForwardStrokeFilter.decideFacing]) and the SAME banding medians
 * ([RepFilter.referenceOf]) with session-wide data.
 *
 * Direction policy (2026-11-22c): the PRIMARY signal is the whole-session vertical-rise vote
 * ([ForwardStrokeFilter.strokeRise]) with hysteresis; the speed-dominance lock below is the
 * FALLBACK for sessions whose vertical vote is undecided (flat technique). See [facing].
 *
 * Fallback direction policy: see [facing] — until each dx group has [MIN_SESSION_GROUP] stroke-like
 * strokes the caller keeps today's per-window vote; after that the session tally decides, the
 * decision is locked, and only strong contrary evidence flips it. An ambiguous session falls back
 * to the per-stroke head read — exactly what the batch does for an ambiguous full clip.
 * No sign is hard-coded: the
 * vote only compares the +dx and −dx groups, so left-handed / mirrored footage works unchanged.
 */
class LiveSessionRepEvidence {

    /** [vote] = the stroke's vertical-rise vote for the facing sign (+1/−1), null = abstained. */
    private class DirectionObs(var peakMs: Long, val positive: Boolean, var peakSpeed: Float, val vote: Float?)
    private class ForwardObs(val peakMs: Long, val peakSpeed: Float)

    private val direction = ArrayList<DirectionObs>()
    private val forward = ArrayList<ForwardObs>()
    private var lock: Float? = null
    private var verticalDecision: Float? = null

    fun reset() {
        direction.clear()
        forward.clear()
        lock = null
        verticalDecision = null
    }

    /**
     * Records a settled stroke's direction evidence: [dx] = [ForwardStrokeFilter.strokeDx],
     * [rise] = [ForwardStrokeFilter.strokeRise] (null = unmeasurable → the stroke abstains from the
     * vertical vote but still feeds the speed-dominance fallback).
     */
    fun recordDirection(peakMs: Long, dx: Float, peakSpeed: Float, rise: Float? = null) {
        if (dx == 0f) return
        val obs = DirectionObs(peakMs, dx > 0f, peakSpeed, ForwardStrokeFilter.verticalVote(dx, rise))
        val near = direction.firstOrNull { abs(it.peakMs - peakMs) <= DEDUP_PEAK_MS }
        if (near != null) {
            // Re-detection of the same stroke: latest observation wins (more settled).
            direction[direction.indexOf(near)] = obs
        } else {
            direction.add(obs)
        }
    }

    /**
     * Facing to hand to [ForwardStrokeFilter.filter]'s `sessionFacing`, or null = "not enough
     * session evidence yet — keep today's per-window behaviour".
     *
     * Once BOTH dx groups hold >= [MIN_SESSION_GROUP] stroke-like observations the session tally
     * is authoritative: the standard vote decides, and a non-null result is LOCKED; a null result
     * (ambiguous, like the batch's full-clip S1 case) yields `SessionFacing(null)` = head-facing
     * fallback, never the unstable window vote. A lock changes only on STRONG contrary evidence
     * ([FLIP_RATIO], >= [MIN_SESSION_GROUP] per group) — it must not wobble around the 1.2 ratio.
     */
    fun facing(): ForwardStrokeFilter.SessionFacing? {
        if (direction.isEmpty()) return null
        // Only stroke-like observations vote: slow junk detections (hand wipes, ball pickups —
        // e.g. 1.5 / 2.8 torso/s next to 5-6 torso/s strokes) would drag one group's median down
        // and flip the vote while there are only a few strokes. Same speed band as [RepFilter].
        val medAll = SignalMath.median(direction.map { it.peakSpeed })
        val voters = direction.filter {
            it.peakSpeed >= medAll / RepFilter.SPEED_BAND && it.peakSpeed <= medAll * RepFilter.SPEED_BAND
        }
        // 1) PRIMARY: whole-session vertical-rise vote, with hysteresis (see [updateVerticalDecision]).
        updateVerticalDecision(voters)
        verticalDecision?.let { d ->
            val drives = voters.filter { it.vote == d }.map { it.peakSpeed }
            return ForwardStrokeFilter.SessionFacing(d, vertical = true, driveSpeed = if (drives.isEmpty()) null else SignalMath.median(drives))
        }
        // 2) Fallback (flat technique / too few decisive strokes): the speed-dominance chain, unchanged.
        val pos = voters.filter { it.positive }.map { it.peakSpeed }
        val neg = voters.filter { !it.positive }.map { it.peakSpeed }
        val enough = pos.size >= MIN_SESSION_GROUP && neg.size >= MIN_SESSION_GROUP
        val current = lock
        if (current != null) {
            val strong = ForwardStrokeFilter.decideFacing(pos, neg, FLIP_RATIO, MIN_SESSION_GROUP)
            if (strong != null && strong != current) lock = strong
        } else if (enough) {
            lock = ForwardStrokeFilter.decideFacing(pos, neg)
        }
        return when {
            lock != null -> ForwardStrokeFilter.SessionFacing(lock)
            enough -> ForwardStrokeFilter.SessionFacing(null)
            else -> null
        }
    }

    /**
     * Whole-session tally of the voters' vertical votes → [verticalDecision]. HYSTERESIS: a first
     * decision needs [ForwardStrokeFilter.VOTE_MAJORITY] (75 %) of >= [ForwardStrokeFilter.MIN_DECISIVE_VOTES]
     * decisive votes; once decided it is HELD until the OTHER side reaches [FLIP_SHARE] (60 %) of the
     * whole-session tally. Between those the decision neither flips nor drops to undecided, so it
     * does not wobble on a 5:4 stretch — yet a wrong early decision (the old speed lock's L-60 flaw)
     * recovers after ~6 genuine strokes, since the signal is ~95 % per stroke and the tally is cumulative.
     */
    private fun updateVerticalDecision(voters: List<DirectionObs>) {
        val pos = voters.count { it.vote != null && it.vote > 0f }
        val neg = voters.count { it.vote != null && it.vote < 0f }
        val current = verticalDecision
        if (current == null) {
            verticalDecision = ForwardStrokeFilter.decideByVotes(pos, neg)
        } else {
            val flipped = ForwardStrokeFilter.decideByVotes(pos, neg, share = FLIP_SHARE)
            if (flipped != null && flipped != current) verticalDecision = flipped
        }
    }

    /** Records a settled stroke that PASSED the direction filter (a forward stroke). */
    fun recordForward(peakMs: Long, peakSpeed: Float) {
        // First settled observation wins (peak speed is stable once settled; re-detections after a
        // left trim are the same stroke).
        if (forward.any { abs(it.peakMs - peakMs) <= DEDUP_PEAK_MS }) return
        forward.add(ForwardObs(peakMs, peakSpeed))
    }

    /**
     * Running-median banding reference (peak speed only), or null until
     * [RepFilter.MIN_STROKES_TO_FILTER] forward strokes have been seen — then the caller keeps
     * the window behaviour (which also passes through below that minimum).
     *
     * Duration is deliberately NOT banded live: a stroke's end boundary depends on whether the
     * next stroke's peak is visible yet (valley clamp), so first-settled durations are bimodal
     * (≈470 ms when chained, 1000–2100 ms when isolated) and a running median bands out genuine
     * strokes (measured on 2026-11-22b S1: 24.30 and 26.40 dropped). Speed is observation-stable.
     */
    fun bandReference(): RepFilter.Reference? {
        if (forward.size < RepFilter.MIN_STROKES_TO_FILTER) return null
        return RepFilter.Reference(SignalMath.median(forward.map { it.peakSpeed }))
    }

    companion object {
        /** Two observations whose peaks are closer than this are the same stroke (< half the 500 ms min peak gap). */
        const val DEDUP_PEAK_MS = 250L

        /** Share of the whole-session vertical tally the OTHER side needs to flip a held vertical decision. */
        const val FLIP_SHARE = 0.6f

        /** Strong-contrary-evidence ratio needed to flip a lock. */
        const val FLIP_RATIO = 1.5f

        /** Stroke-like observations per dx-sign group before the session tally is authoritative. */
        const val MIN_SESSION_GROUP = 3
    }
}
