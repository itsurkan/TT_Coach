package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.SignalMath
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Drops wrist-speed peaks that are NOT forward strokes. Real footage shows ~half of
 * all speed peaks are recovery swings (return to ready) — same speed/duration class
 * as strokes, so RepFilter's banding cannot separate them. A forehand-drive forward
 * stroke moves the wrist in the player's FACING direction during the final
 * ~100 ms approach into the speed peak; recovery moves opposite. (Direction is
 * NOT read start→peak — see [wristDx] and DESIGN_LIMITATIONS L-28.)
 *
 * Facing is resolved at the SESSION level, not per stroke: on real footage the
 * per-frame head read (AngleCalculations2D.facingSign, nose vs shoulder-mid) is
 * noise — it oscillates with swing posture (andrii_1_rtm: 475 frames +1 vs 628 −1,
 * perfectly anti-correlated with swing phase at stroke-start frames, killing 23/23
 * strokes). Instead, strokes are grouped by wrist-dx sign and the group whose median
 * peak speed dominates by [SPEED_DOMINANCE_RATIO] is taken as forward — the drive
 * accelerates into contact, the recovery is a relaxed return (fixture: 8.1 vs 6.1).
 * When neither group dominates (or only one direction exists) the per-stroke head
 * read is the fallback, so synthetic/ambiguous inputs keep the conservative rule.
 *
 * DECISION ORDER (2026-11-22c): the PRIMARY session signal is the vertical-rise vote
 * ([strokeRise] / [verticalVote] / [decideByVotes]): a drive rises into contact and keeps
 * rising through the follow-through, the recovery swing falls back to ready — on 157 peaks of
 * 7 recordings that read forward-vs-recovery per stroke at ~97 % where speed managed 73 %.
 * Only when that vote is undecided (flat technique: too few decisive strokes, or no clear
 * majority) does the chain below run unchanged: speed-dominance, then head facing.
 *
 * Strokes whose direction cannot be verified (gated wrist at either end, or — in
 * the fallback — indeterminate facing) are dropped: an unverifiable rep must not
 * enter a baseline or trigger feedback.
 */
object ForwardStrokeFilter {

    /**
     * Forward swings must beat the opposite-direction group by this factor of
     * median peak speed before speed dominance decides the session facing.
     * Fixture ratio is ~1.33; ties (synthetic fixtures) fall back to head facing.
     */
    const val SPEED_DOMINANCE_RATIO = 1.2f

    /**
     * Each dx-direction group must hold at least this many strokes before the
     * speed-dominance vote may decide the session facing — a single junk detection
     * must not be able to flip the session's facing vote.
     */
    const val MIN_GROUP_SIZE = 2

    /**
     * Direction is read over this window of APPROACH into the peak. ~100 ms is
     * long enough to span RTMPose jitter at any supported fps (≥1 frame even at
     * 10 fps fixtures) and short enough to stay inside the drive's final
     * acceleration regardless of where the start boundary landed (L-28).
     */
    const val PEAK_APPROACH_WINDOW_MS = 100L

    /** Rise is read over the [RISE_BEFORE_WINDOW_MS] BEFORE the wrist-speed peak ... */
    const val RISE_BEFORE_WINDOW_MS = 200L

    /** ... plus the [RISE_AFTER_WINDOW_MS] AFTER it (the follow-through keeps rising on a drive). */
    const val RISE_AFTER_WINDOW_MS = 150L

    /**
     * A window frame is accepted when its timestamp is within this of the target ms; farther
     * (dropped frames, clip edge, trimmed live buffer) = the stroke abstains rather than reading a
     * different window.
     */
    const val RISE_FRAME_TOLERANCE_MS = 75L

    /**
     * |rise| (torso lengths, [strokeRise] = before + after) below this ABSTAINS. Measured on 157
     * peaks (tmp/direction_feature_measurement.md): at 0 the sign is wrong on 7 strokes, at 0.10 on
     * 1, and 0.15 still leaves that 1 while abstaining on 12 % (19/157) of strokes; 0.30 would be
     * flawless but abstains on 20 %. 0.15 = conservative: the near-flat strokes whose sign is
     * noise do not vote, and a missing vote costs nothing (the session needs only
     * [MIN_DECISIVE_VOTES] decisive ones).
     */
    const val RISE_ABSTAIN = 0.15f

    /** See [hasDriveIntensity]. */
    const val ABSTAIN_MIN_SPEED_RATIO = 0.8f

    /**
     * Decisive (non-abstaining) votes needed before the vertical vote may decide at all. At ~95 %
     * per-stroke accuracy, 4 votes already decided every sliding N=4/6/10 window of all 7
     * recordings with 0 wrong decisions (the speed vote: 3 wrong).
     */
    const val MIN_DECISIVE_VOTES = 4

    /**
     * Winning side's share of the decisive votes needed to decide. 0.75 allows one dissenting
     * stroke in four (a mis-read stroke must not veto the session) yet rejects 3:2 and 5:5
     * flat-technique noise, which stays undecided and falls back to speed-dominance.
     */
    const val VOTE_MAJORITY = 0.75f

    /**
     * A facing decided OUTSIDE the call (e.g. [LiveSessionRepEvidence], accumulated over a whole
     * live session instead of one rolling window). [facing] = +1/−1 to use that direction, or
     * null to say "the session evidence is ambiguous" → per-stroke head-facing fallback, exactly
     * as the batch does for a clip whose speed groups do not dominate.
     */
    class SessionFacing(
        val facing: Float?,
        val vertical: Boolean = false,
        /** Median peak speed of the session's decisive drives (vertical decision only); null = unknown. */
        val driveSpeed: Float? = null
    )

    /**
     * @param sessionFacing when non-null it REPLACES the vote over [strokes] (live path); null
     * keeps the full-clip behaviour used by calibration/analysis: vertical vote, then speed
     * dominance, then head facing.
     * @param xScale x-scale ([com.ttcoachai.shared.models.ViewGeometry.xScale]) used ONLY to
     * normalise by torso length in [strokeRise]; callers with an aspect ratio pass it.
     */
    fun filter(
        strokes: List<Stroke2D>,
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        sessionFacing: SessionFacing? = null,
        xScale: Float = 1f
    ): List<Stroke2D> {
        val verified = strokes.mapNotNull { stroke ->
            strokeDx(stroke, frames, handedness, minScore)?.let { dx -> stroke to dx }
        }
        val vertFacing = if (sessionFacing == null) verticalFacing(verified, frames, handedness, minScore, xScale) else null
        val facing = if (sessionFacing != null) sessionFacing.facing else vertFacing ?: speedDominantFacing(verified)
        val vertical = if (sessionFacing != null) sessionFacing.vertical else vertFacing != null
        // Reference intensity for the abstaining-stroke rule: median speed of the decisive drives.
        val driveSpeed: Float? = if (!vertical || facing == null) null
        else if (sessionFacing != null) sessionFacing.driveSpeed
        else medianDriveSpeed(verified, frames, handedness, minScore, xScale, facing)
        return if (facing != null) {
            verified.filter { (stroke, dx) ->
                if (dx * facing <= 0f) return@filter false
                // PER-STROKE VETO (only when the vertical vote decided): a stroke whose OWN decisive
                // vertical vote contradicts the session facing (dx forward but it clearly falls =
                // a recovery) is dropped. Abstaining strokes are still kept by dx alone.
                if (!vertical) return@filter true
                val rise = strokeRise(stroke, frames, handedness, minScore, xScale)
                val own = verticalVote(dx, rise)
                when {
                    own != null -> own == facing
                    // unmeasurable rise (clip edge, gated wrist) is missing data, not weakness: keep by dx
                    rise == null -> true
                    else -> hasDriveIntensity(stroke.peakSpeed, driveSpeed)
                }
            }.map { it.first }
        } else {
            verified.filter { (stroke, dx) ->
                val headFacing = headFacingAtStart(stroke, frames, minScore)
                headFacing != null && dx * headFacing > 0f
            }.map { it.first }
        }
    }

    /**
     * Wrist x-displacement over the ~[PEAK_APPROACH_WINDOW_MS] approach INTO the
     * peak: x[peak] − x[approach], where approach is reached by walking back
     * from the peak while each step stays within [PEAK_APPROACH_WINDOW_MS] of it
     * (the earliest frame still inside that window), clamped to startFrame; null
     * when the wrist is gated at
     * either end. Start→peak displacement is deliberately NOT used: on continuous
     * play the smoothed speed never drops below the boundary floor between swings,
     * startFrame bleeds into the previous follow-through, and true drives read
     * backward (L-28 — video_4 dropped 7 of 12 drives). The drive accelerates
     * into the peak, so the approach direction IS the stroke direction.
     */
    internal fun strokeDx(
        stroke: Stroke2D,
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        minScore: Float
    ): Float? {
        val wristIdx = Coco17.wrist(handedness)
        val peakFrame = frames.getOrNull(stroke.peakFrame) ?: return null
        var a = stroke.peakFrame
        while (a > stroke.startFrame &&
            peakFrame.timestampMs - frames[a - 1].timestampMs <= PEAK_APPROACH_WINDOW_MS
        ) a--
        val approach = frames.getOrNull(a)?.keypoints?.getOrNull(wristIdx)
            ?.takeIf { it.score >= minScore } ?: return null
        val peak = peakFrame.keypoints.getOrNull(wristIdx)
            ?.takeIf { it.score >= minScore } ?: return null
        return peak.x - approach.x
    }

    /**
     * THE per-stroke vertical-rise feature (single formula, shared by batch and live): the hitting
     * wrist's upward movement over the [RISE_BEFORE_WINDOW_MS] before the wrist-speed peak PLUS
     * over the [RISE_AFTER_WINDOW_MS] after it, divided by the stroke's median torso length;
     * UP is positive. A drive rises into contact and on into the follow-through (> 0), the
     * recovery swing falls back to ready (< 0).
     *
     * Local windows around the PEAK, never start→end: stroke boundaries bleed into neighbouring
     * strokes on continuous play (L-28), and start/end both sit at the "ready" pose, so the
     * start→end rise reads 52 % on video_3. Windows use real timestamps (fps-independent).
     * Torso = hypot(Δx · [xScale], Δy) shoulder-mid → hip-mid, matching the rest of the 2D code;
     * the rise itself is purely vertical so it needs no x correction. Null (abstain) when the
     * wrist is gated or a window frame is missing, or no torso is measurable.
     */
    internal fun strokeRise(
        stroke: Stroke2D,
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        minScore: Float,
        xScale: Float
    ): Float? {
        val wristIdx = Coco17.wrist(handedness)
        val peakFrame = frames.getOrNull(stroke.peakFrame) ?: return null
        val peakWrist = peakFrame.keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: return null
        val before = nearestFrame(frames, stroke.peakFrame, -RISE_BEFORE_WINDOW_MS) ?: return null
        val after = nearestFrame(frames, stroke.peakFrame, RISE_AFTER_WINDOW_MS) ?: return null
        val wBefore = frames[before].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: return null
        val wAfter = frames[after].keypoints.getOrNull(wristIdx)?.takeIf { it.score >= minScore } ?: return null
        val torso = medianTorso(stroke, frames, minScore, xScale) ?: return null
        if (torso <= 0f) return null
        // image y grows downward: rising = y decreasing
        val riseBefore = wBefore.y - peakWrist.y
        val riseAfter = peakWrist.y - wAfter.y
        return (riseBefore + riseAfter) / torso
    }

    /** Index of the frame nearest to peak + [offsetMs] (walking from the peak), within [RISE_FRAME_TOLERANCE_MS]. */
    private fun nearestFrame(frames: List<PoseFrame2D>, peak: Int, offsetMs: Long): Int? {
        val target = frames[peak].timestampMs + offsetMs
        var i = peak
        if (offsetMs < 0) {
            while (i > 0 && frames[i].timestampMs > target) i--
            if (i + 1 <= peak && abs(frames[i + 1].timestampMs - target) < abs(frames[i].timestampMs - target)) i++
        } else {
            while (i < frames.lastIndex && frames[i].timestampMs < target) i++
            if (i - 1 >= peak && abs(frames[i - 1].timestampMs - target) < abs(frames[i].timestampMs - target)) i--
        }
        return i.takeIf { abs(frames[it].timestampMs - target) <= RISE_FRAME_TOLERANCE_MS }
    }

    private fun medianTorso(stroke: Stroke2D, frames: List<PoseFrame2D>, minScore: Float, xScale: Float): Float? {
        val lens = ArrayList<Float>()
        for (i in stroke.startFrame..stroke.endFrame) {
            val kp = frames.getOrNull(i)?.keypoints ?: continue
            val ls = kp.getOrNull(Coco17.LEFT_SHOULDER)?.takeIf { it.score >= minScore } ?: continue
            val rs = kp.getOrNull(Coco17.RIGHT_SHOULDER)?.takeIf { it.score >= minScore } ?: continue
            val lh = kp.getOrNull(Coco17.LEFT_HIP)?.takeIf { it.score >= minScore } ?: continue
            val rh = kp.getOrNull(Coco17.RIGHT_HIP)?.takeIf { it.score >= minScore } ?: continue
            lens += hypot(((ls.x + rs.x) / 2f - (lh.x + rh.x) / 2f) * xScale, (ls.y + rs.y) / 2f - (lh.y + rh.y) / 2f)
        }
        return if (lens.isEmpty()) null else SignalMath.median(lens)
    }

    /**
     * One stroke's vote for the session FACING sign: a rising stroke votes "forward = its own dx
     * sign", a falling one votes the opposite, and |[rise]| < [RISE_ABSTAIN] (or a missing
     * rise / zero dx) abstains → null. Handedness-agnostic: only dx and rise signs are used.
     */
    internal fun verticalVote(dx: Float, rise: Float?): Float? {
        if (rise == null || dx == 0f || abs(rise) < RISE_ABSTAIN) return null
        val dxSign = if (dx > 0f) 1f else -1f
        return if (rise > 0f) dxSign else -dxSign
    }

    /**
     * THE vote decision (shared by batch and the live accumulator): +1/−1 when the winning side
     * holds >= [share] of the decisive votes and there are >= [minVotes] of them; else null.
     */
    internal fun decideByVotes(
        positive: Int,
        negative: Int,
        minVotes: Int = MIN_DECISIVE_VOTES,
        share: Float = VOTE_MAJORITY
    ): Float? {
        val total = positive + negative
        if (total < minVotes) return null
        return when {
            positive >= total * share -> 1f
            negative >= total * share -> -1f
            else -> null
        }
    }

    /**
     * INTENSITY RULE (shared by batch and live): a stroke whose own vertical vote ABSTAINS with a MEASURED near-flat rise is kept
     * as forward by dx alone only if it is stroke-like — peak speed >= [ABSTAIN_MIN_SPEED_RATIO] x the
     * median speed of the session's decisive drives. Start-of-clip hand movements that merely drift
     * forward (video_4 2.28 s / 2.52 s: dx +0.03/+0.05, rise ~0, speed 0.6-0.73 x the drives) are
     * not strokes. Measured abstaining real drives sit at 0.88-1.21 x (S2, run2), so 0.8 keeps them
     * with margin and drops the 0.57-0.73 x junk. No reference known => keep.
     */
    internal fun hasDriveIntensity(peakSpeed: Float, driveSpeed: Float?): Boolean =
        driveSpeed == null || peakSpeed >= ABSTAIN_MIN_SPEED_RATIO * driveSpeed

    internal fun medianDriveSpeed(
        verified: List<Pair<Stroke2D, Float>>,
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        minScore: Float,
        xScale: Float,
        facing: Float
    ): Float? {
        val speeds = verified.filter { (stroke, dx) ->
            verticalVote(dx, strokeRise(stroke, frames, handedness, minScore, xScale)) == facing
        }.map { it.first.peakSpeed }
        return if (speeds.isEmpty()) null else SignalMath.median(speeds)
    }

    private fun verticalFacing(
        verified: List<Pair<Stroke2D, Float>>,
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        minScore: Float,
        xScale: Float
    ): Float? {
        var pos = 0
        var neg = 0
        for ((stroke, dx) in verified) {
            val vote = verticalVote(dx, strokeRise(stroke, frames, handedness, minScore, xScale)) ?: continue
            if (vote > 0f) pos++ else neg++
        }
        return decideByVotes(pos, neg)
    }

    /**
     * Session facing from speed asymmetry: +1/−1 when the corresponding dx-sign
     * group's median peak speed dominates the other by [SPEED_DOMINANCE_RATIO];
     * null when either group has fewer than [MIN_GROUP_SIZE] strokes (covers the
     * empty/single-direction case) or neither dominates.
     */
    private fun speedDominantFacing(verified: List<Pair<Stroke2D, Float>>): Float? =
        decideFacing(
            verified.filter { it.second > 0f }.map { it.first.peakSpeed },
            verified.filter { it.second < 0f }.map { it.first.peakSpeed }
        )

    /**
     * THE speed-dominance vote (single formula, shared by the batch filter and the live
     * session accumulator): +1/−1 when the +dx / −dx group's median peak speed beats the other
     * by [ratio]; null when either group has fewer than [minGroup] strokes or neither dominates.
     * Handedness-agnostic: it only compares the two dx-sign groups.
     */
    internal fun decideFacing(
        posSpeeds: List<Float>,
        negSpeeds: List<Float>,
        ratio: Float = SPEED_DOMINANCE_RATIO,
        minGroup: Int = MIN_GROUP_SIZE
    ): Float? {
        if (posSpeeds.size < minGroup || negSpeeds.size < minGroup) return null
        val posMed = SignalMath.median(posSpeeds)
        val negMed = SignalMath.median(negSpeeds)
        return when {
            posMed >= negMed * ratio -> 1f
            negMed >= posMed * ratio -> -1f
            else -> null
        }
    }

    private fun headFacingAtStart(
        stroke: Stroke2D,
        frames: List<PoseFrame2D>,
        minScore: Float
    ): Float? {
        val kp = frames.getOrNull(stroke.startFrame)?.keypoints ?: return null
        val ls = kp.getOrNull(Coco17.LEFT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        val rs = kp.getOrNull(Coco17.RIGHT_SHOULDER)?.takeIf { it.score >= minScore } ?: return null
        return AngleCalculations2D.facingSign(kp, (ls.x + rs.x) / 2f, minScore)
    }
}
