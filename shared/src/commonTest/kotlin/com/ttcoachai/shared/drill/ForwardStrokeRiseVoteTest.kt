package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The vertical-rise forward/recovery vote ([ForwardStrokeFilter.strokeRise] / [verticalVote] / [decideByVotes]). */
class ForwardStrokeRiseVoteTest {

    private val torso = 0.25f // shoulder y .30, hip y .55

    private class Spec(val dxSign: Float, val rise: Float, val speed: Float)

    /**
     * Each stroke owns 12 frames at 50 ms; peak at index 6. The wrist sits at y0 at the peak, was
     * [rise] torso lengths lower on screen (y larger) 200 ms before it and ends 150 ms after it
     * [rise] torso lengths higher (y smaller) — so +[rise] = "rising" on both windows. dx over the
     * 100 ms approach = [dxSign] * 0.1.
     */
    private fun session(specs: List<Spec>, hand: Handedness = Handedness.RIGHT): Pair<List<PoseFrame2D>, List<Stroke2D>> {
        val wristIdx = Coco17.wrist(hand)
        val frames = ArrayList<PoseFrame2D>()
        val strokes = ArrayList<Stroke2D>()
        specs.forEachIndexed { i, sp ->
            val base = 12 * i
            val y0 = 0.4f
            for (k in 0 until 12) {
                val x = when {
                    k <= 4 -> 0.5f
                    k == 5 -> 0.5f + sp.dxSign * 0.05f
                    k == 6 -> 0.5f + sp.dxSign * 0.1f
                    else -> 0.5f + sp.dxSign * 0.1f
                }
                // y: 200 ms before peak (k=2) = y0 + rise*torso; 150 ms after (k=9) = y0 - rise*torso
                val y = when {
                    k <= 2 -> y0 + sp.rise * torso
                    k < 6 -> y0 + sp.rise * torso * (6 - k) / 4f
                    k == 6 -> y0
                    k < 9 -> y0 - sp.rise * torso * (k - 6) / 3f
                    else -> y0 - sp.rise * torso
                }
                val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
                kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.49f, 0.30f, 1f)
                kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.51f, 0.30f, 1f)
                kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, 1f)
                kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, 1f)
                kp[wristIdx] = Keypoint2D(x, y, 1f)
                frames += PoseFrame2D(frames.size, (base + k) * 50L, kp)
            }
            strokes += Stroke2D(i, base, base + 6, base + 11, sp.speed)
        }
        return frames to strokes
    }

    private fun one(dxSign: Float, rise: Float, hand: Handedness = Handedness.RIGHT) =
        session(listOf(Spec(dxSign, rise, 6f)), hand)

    private fun riseOf(dxSign: Float, rise: Float, hand: Handedness = Handedness.RIGHT): Float? {
        val (f, s) = one(dxSign, rise, hand)
        return ForwardStrokeFilter.strokeRise(s[0], f, hand, 0.3f, 1f)
    }

    @Test fun risingStrokeReadsPositiveAndVotesForItsDxSign() {
        val r = assertNotNull(riseOf(+1f, 0.5f))
        assertTrue(r > ForwardStrokeFilter.RISE_ABSTAIN, "rising stroke must read well above the abstain threshold: $r")
        assertEquals(+1f, ForwardStrokeFilter.verticalVote(dx = 0.1f, rise = r))
        assertEquals(-1f, ForwardStrokeFilter.verticalVote(dx = -0.1f, rise = r), "a rising -x stroke votes facing -x")
    }

    @Test fun fallingStrokeVotesTheOppositeOfItsDx() {
        val r = assertNotNull(riseOf(-1f, -0.5f))
        assertTrue(r < -ForwardStrokeFilter.RISE_ABSTAIN, "falling stroke reads negative: $r")
        assertEquals(+1f, ForwardStrokeFilter.verticalVote(dx = -0.1f, rise = r), "falling -x stroke = recovery, so forward is +x")
    }

    @Test fun nearZeroRiseAbstains() {
        val r = assertNotNull(riseOf(+1f, 0.02f))
        assertNull(ForwardStrokeFilter.verticalVote(dx = 0.1f, rise = r))
        assertNull(ForwardStrokeFilter.verticalVote(dx = 0.1f, rise = null))
        assertNull(ForwardStrokeFilter.verticalVote(dx = 0f, rise = 0.9f))
    }

    @Test fun leftHandedUsesTheLeftWristAndMirrorsTheVote() {
        // Mirrored footage of a left-hander: rising stroke moving -x. Same vote logic, no sign hard-coded.
        val r = assertNotNull(riseOf(-1f, 0.5f, Handedness.LEFT))
        assertTrue(r > ForwardStrokeFilter.RISE_ABSTAIN)
        assertEquals(-1f, ForwardStrokeFilter.verticalVote(dx = -0.1f, rise = r))
        // The right wrist of that same clip is parked at the default and must not be read.
        val (f, s) = one(-1f, 0.5f, Handedness.LEFT)
        val rightRead = ForwardStrokeFilter.strokeRise(s[0], f, Handedness.RIGHT, 0.3f, 1f)
        assertTrue(rightRead == null || kotlin.math.abs(rightRead) < ForwardStrokeFilter.RISE_ABSTAIN)
    }

    @Test fun missingFootageAfterThePeakAbstains() {
        val (f, s) = one(+1f, 0.5f)
        assertNull(ForwardStrokeFilter.strokeRise(s[0], f.take(8), Handedness.RIGHT, 0.3f, 1f), "no frame ~150 ms after the peak")
    }

    @Test fun gatedWristAbstains() {
        val (f, s) = one(+1f, 0.5f)
        val gated = f.map { fr ->
            val kp = fr.keypoints.toMutableList()
            kp[Coco17.RIGHT_WRIST] = kp[Coco17.RIGHT_WRIST].copy(score = 0.1f)
            fr.copy(keypoints = kp)
        }
        assertNull(ForwardStrokeFilter.strokeRise(s[0], gated, Handedness.RIGHT, 0.3f, 1f))
    }

    @Test fun decideByVotesNeedsMinimumAndClearMajority() {
        val min = ForwardStrokeFilter.MIN_DECISIVE_VOTES
        assertNull(ForwardStrokeFilter.decideByVotes(min - 1, 0), "too few decisive votes")
        assertEquals(1f, ForwardStrokeFilter.decideByVotes(min, 0))
        assertEquals(-1f, ForwardStrokeFilter.decideByVotes(0, min))
        assertNull(ForwardStrokeFilter.decideByVotes(5, 5), "tie")
        assertNull(ForwardStrokeFilter.decideByVotes(6, 4), "60/40 is not a clear majority")
        assertEquals(1f, ForwardStrokeFilter.decideByVotes(9, 3), "75% is")
    }

    // ---- filter-level decisions ----

    @Test fun verticalVoteBeatsSpeedDominanceWhenTheyDisagree() {
        // Recovery swings (falling, -x) are FASTER than the drives (rising, +x): speed-dominance alone
        // keeps the -x group; the vertical vote must keep the +x drives.
        val specs = listOf(
            Spec(+1f, 0.5f, 5f), Spec(-1f, -0.5f, 7f), Spec(+1f, 0.45f, 5f), Spec(-1f, -0.5f, 7.1f),
            Spec(+1f, 0.5f, 5.1f), Spec(-1f, -0.4f, 7f)
        )
        val (f, strokes) = session(specs)
        val kept = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT)
        assertEquals(listOf(strokes[0], strokes[2], strokes[4]), kept)
    }

    @Test fun verticalVoteWorksWithOnlyOneDirectionPresent() {
        // The group-median speed vote needs >= 2 strokes per direction; the vertical vote does not.
        val (f, strokes) = session(List(5) { Spec(+1f, 0.5f, 5f) } + Spec(-1f, -0.5f, 5f))
        assertEquals(strokes.take(5), ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT))
    }

    @Test fun flatTechniqueFallsBackToSpeedDominanceUnchanged() {
        // No vertical movement at all: every stroke abstains, so the decision is exactly today's
        // speed-dominance result (fast +x group kept; head facing contradicts and must be overridden).
        val specs = listOf(
            Spec(+1f, 0f, 8f), Spec(+1f, 0f, 8.2f), Spec(+1f, 0f, 7.9f), Spec(-1f, 0f, 6f), Spec(-1f, 0f, 6.1f)
        )
        val (f, strokes) = session(specs)
        assertEquals(strokes.take(3), ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT))
    }

    @Test fun mirroredLeftHandedSessionKeepsMirroredDrives() {
        val specs = listOf(
            Spec(-1f, 0.5f, 5f), Spec(+1f, -0.5f, 7f), Spec(-1f, 0.45f, 5f), Spec(+1f, -0.5f, 7.1f),
            Spec(-1f, 0.5f, 5.1f), Spec(+1f, -0.4f, 7f)
        )
        val (f, strokes) = session(specs, Handedness.LEFT)
        assertEquals(listOf(strokes[0], strokes[2], strokes[4]), ForwardStrokeFilter.filter(strokes, f, Handedness.LEFT))
    }

    @Test fun vetoDropsDxForwardStrokeThatClearlyFalls() {
        // 5 drives (+x, rising) decide facing +1; the 6th moves +x (dx forward) but clearly falls: vetoed.
        val specs = List(5) { Spec(+1f, 0.5f, 5f) } + Spec(+1f, -0.5f, 5f) + Spec(+1f, 0.02f, 5f)
        val (f, strokes) = session(specs)
        val kept = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT)
        assertEquals(strokes.take(5) + strokes[6], kept, "falling stroke vetoed, abstaining stroke kept by dx")
    }

    @Test fun vetoAlsoAppliesToLiveSessionFacing() {
        val (f, strokes) = session(listOf(Spec(+1f, 0.5f, 5f), Spec(+1f, -0.5f, 5f)))
        val kept = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT, sessionFacing = ForwardStrokeFilter.SessionFacing(1f, vertical = true))
        assertEquals(listOf(strokes[0]), kept)
        val speedOnly = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT, sessionFacing = ForwardStrokeFilter.SessionFacing(1f))
        assertEquals(strokes, speedOnly, "no veto when the facing did not come from the vertical vote")
    }

    @Test fun slowAbstainingStrokeIsNotStrokeLikeButFastOneIs() {
        val specs = List(5) { Spec(+1f, 0.5f, 5f) } + Spec(+1f, 0.02f, 2.7f) + Spec(+1f, 0.02f, 4.5f)
        val (f, strokes) = session(specs)
        val kept = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT)
        assertEquals(strokes.take(5) + strokes[6], kept, "0.54x abstainer dropped, 0.9x abstainer kept")
        val live = ForwardStrokeFilter.filter(strokes, f, Handedness.RIGHT,
            sessionFacing = ForwardStrokeFilter.SessionFacing(1f, vertical = true, driveSpeed = 5f))
        assertEquals(kept, live, "live path uses the same rule")
        assertTrue(ForwardStrokeFilter.hasDriveIntensity(1f, null), "no reference -> keep")
    }
}
