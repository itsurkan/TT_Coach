package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseSequence2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke-test reps the player performed with deliberate stance faults (rep numbers are 1-based among
 * reps with placementOk). Whole-stroke front-leg sampling must see them; wind-up sampling cannot.
 */
class WholeStrokeStanceFixtureTest {

    private val shipped = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)

    private fun replay(
        seq: PoseSequence2D,
        sampling: PostureSampling = shipped.postureSampling,
        bands: Map<String, ClosedRange<Double>> = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7,
        hipTravelMaxTorso: Float = shipped.hipTravelMaxTorso
    ): List<RepEvent> {
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands),
            aspectRatio = seq.aspectRatio,
            rules = emptyList(),
            handedness = Handedness.RIGHT,
            cameraYawDeg = null,
            hipTravelMaxTorso = hipTravelMaxTorso,
            metricBands = bands,
            postureSampling = sampling
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        return reps.filter { it.placementOk }
    }

    private fun check(
        seq: PoseSequence2D,
        repCount: Int,
        firstRep: Int,
        expected: List<Double>,
        direction: CueDirection,
        bands: Map<String, ClosedRange<Double>> = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
    ) {
        val reps = replay(seq, bands = bands)
        assertEquals(repCount, reps.size, "placement-ok rep count")
        expected.forEachIndexed { i, value ->
            val rep = reps[firstRep - 1 + i]
            val knee = rep.metrics.getValue(DrillMetrics.METRIC_KNEE_BEND)
            assertEquals(value, knee, 1.0, "rep ${firstRep + i} knee_bend")
            assertTrue(
                rep.cues.any { it.metricKey == DrillMetrics.METRIC_KNEE_BEND && it.direction == direction },
                "rep ${firstRep + i} knee=$knee must cue $direction, got ${rep.cues}"
            )
        }
    }

    @Test fun deepRepsOfSessionS1CueTooLow() =
        check(TestFixturesV2.smokeBS1Mp(), 16, 7, listOf(80.0, 78.0, 96.0), CueDirection.TOO_LOW)

    @Test fun deepRepsOfRun2CueTooLow() =
        check(TestFixturesV2.smokeRun2Side45Mp(), 23, 11, listOf(83.0, 82.0, 86.0), CueDirection.TOO_LOW)

    @Test fun uprightRepsOfRun1CueTooHigh() =
        check(TestFixturesV2.smokeRun1SideMp(), 17, 7, listOf(160.0, 155.0, 161.0), CueDirection.TOO_HIGH)

    /** The lesson norm is wide: the one missed fault is the deep rep with the knee at 96 degrees. */
    @Test fun topspinBandsCueEightOfTheNineLegFaults() {
        fun faults(seq: PoseSequence2D, firstRep: Int, direction: CueDirection): List<Pair<Double, Boolean>> =
            replay(seq, bands = ShippedBaselines.FOREHAND_TOPSPIN_BANDS).drop(firstRep - 1).take(3).map { rep ->
                rep.metrics.getValue(DrillMetrics.METRIC_KNEE_BEND) to
                    rep.cues.any { it.metricKey == DrillMetrics.METRIC_KNEE_BEND && it.direction == direction }
            }
        val all = faults(TestFixturesV2.smokeBS1Mp(), 7, CueDirection.TOO_LOW) +
            faults(TestFixturesV2.smokeRun2Side45Mp(), 11, CueDirection.TOO_LOW) +
            faults(TestFixturesV2.smokeRun1SideMp(), 7, CueDirection.TOO_HIGH)
        println("TOPSPIN leg faults: $all")
        assertEquals(9, all.size)
        assertEquals(8, all.count { it.second }, "$all")
        assertEquals(96.0, all.single { !it.second }.first, 1.0)
    }

    @Test fun lowArmDriveBandsCueAllNineLegFaults() =
        cuesAllNineLegFaults(ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS)

    @Test fun highArmDriveBandsCueAllNineLegFaults() =
        cuesAllNineLegFaults(ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS)

    /** The pooled fallback's knee band is wide, but all 9 deliberate leg faults are still outside it. */
    @Test fun pooledDriveBandsCueAllNineLegFaults() = cuesAllNineLegFaults(ShippedBaselines.FOREHAND_DRIVE_BANDS)

    private fun cuesAllNineLegFaults(bands: Map<String, ClosedRange<Double>>) {
        check(TestFixturesV2.smokeBS1Mp(), 16, 7, listOf(80.0, 78.0, 96.0), CueDirection.TOO_LOW, bands)
        check(TestFixturesV2.smokeRun2Side45Mp(), 23, 11, listOf(83.0, 82.0, 86.0), CueDirection.TOO_LOW, bands)
        check(TestFixturesV2.smokeRun1SideMp(), 17, 7, listOf(160.0, 155.0, 161.0), CueDirection.TOO_HIGH, bands)
    }

    @Test fun oldGeneralSetupCuesFewerOfTheNineFaults() {
        val general = MovementProfile.forKey(MovementProfile.GENERAL)
        fun old(seq: PoseSequence2D, firstRep: Int, direction: CueDirection): Int {
            val reps = replay(
                seq, general.postureSampling, ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V6, general.hipTravelMaxTorso
            )
            return reps.drop(firstRep - 1).take(3).count { rep ->
                rep.cues.any { it.metricKey == DrillMetrics.METRIC_KNEE_BEND && it.direction == direction }
            }
        }
        val cued = old(TestFixturesV2.smokeBS1Mp(), 7, CueDirection.TOO_LOW) +
            old(TestFixturesV2.smokeRun2Side45Mp(), 11, CueDirection.TOO_LOW) +
            old(TestFixturesV2.smokeRun1SideMp(), 7, CueDirection.TOO_HIGH)
        println("OLD_GENERAL cued=$cued of 9")
        assertTrue(cued < 9, "old General setup cued $cued of 9")
    }

    /** A built-in drill must cue little on the recordings it was made from (the owner's, RTMPose exports). */
    @Test fun bigSwingTopspinRarelyCuesItsOwnRecordings() {
        val clips = listOf("video_3" to TestFixturesV2.loadVideo3Rtm(), "video_4" to TestFixturesV2.loadVideo4Rtm())
        var strokes = 0
        var clean = 0
        for ((name, seq) in clips) {
            val reps = replay(seq, bands = ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS)
            val own = reps.filter { (it.metrics[DrillMetrics.METRIC_ELBOW_WORK] ?: 0.0) >= 10.0 }
            strokes += own.size
            clean += own.count { it.cues.isEmpty() }
            println("BIG_SWING $name: placementOk=${reps.size} elbow_work>=10=${own.size} noCue=${own.count { it.cues.isEmpty() }}")
            own.filter { it.cues.isNotEmpty() }.forEach { rep ->
                println("BIG_SWING $name rep@${rep.peakMs}: " + rep.cues.joinToString {
                    "${it.metricKey} ${it.direction} ${rep.metrics[it.metricKey]}"
                })
            }
        }
        println("BIG_SWING total: noCue=$clean of $strokes")
        assertTrue(strokes > 0)
        assertTrue(clean >= 0.8 * strokes, "no cue on $clean of $strokes")
    }

    /** Why whole-stroke sampling exists: at wind-up the back knee looks straight even in a deep squat. */
    @Test fun windupSamplingDoesNotSeeTheDeepSquats() {
        val deep = replay(TestFixturesV2.smokeBS1Mp(), PostureSampling.WINDUP).subList(6, 9) +
            replay(TestFixturesV2.smokeRun2Side45Mp(), PostureSampling.WINDUP).subList(10, 13)
        for (rep in deep) {
            val knee = rep.metrics[DrillMetrics.METRIC_KNEE_BEND]
            assertTrue(knee == null || knee >= 120.0, "wind-up knee_bend=$knee")
        }
    }
}
