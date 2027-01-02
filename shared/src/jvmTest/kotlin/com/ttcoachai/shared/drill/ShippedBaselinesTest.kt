package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRuleFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShippedBaselinesTest {

    /** ALL_KEYS the Andrii baseline carries (it has no elbow_windup/elbow_work/shoulder_turn). */
    private val ANDRII_KEYS = DrillMetrics.ALL_KEYS -
        DrillMetrics.METRIC_ELBOW_WINDUP - DrillMetrics.METRIC_ELBOW_WORK - DrillMetrics.METRIC_SHOULDER_TURN

    @Test
    fun baselineHasAllAndriiMetricKeys() {
        // Andrii baseline predates elbow_windup/elbow_work (restored in Task 4)
        for (key in ANDRII_KEYS) {
            assertTrue(
                key in ShippedBaselines.FOREHAND_ANDRII.metricStats,
                "FOREHAND_ANDRII.metricStats must contain $key"
            )
        }
    }

    @Test
    fun baselineHasPlausibleHandednessAndRepCount() {
        assertEquals("right", ShippedBaselines.FOREHAND_ANDRII.drillerHandedness)
        assertTrue(ShippedBaselines.FOREHAND_ANDRII.repCount > 0)
        assertTrue(ShippedBaselines.FOREHAND_ANDRII.qualityScore in 0.0..1.0)
    }

    @Test
    fun defaultBandsCoversAllAndriiKeysWithMinLessThanMax() {
        val bands = ShippedBaselines.defaultBands()
        assertEquals(ANDRII_KEYS.toSet(), bands.keys)
        for ((key, band) in bands) {
            assertTrue(band.start < band.endInclusive, "$key band must have min < max")
        }
    }

    @Test
    fun defaultBandsMatchMeanPlusMinusTwoSigmaIndependently() {
        val bands = ShippedBaselines.defaultBands()
        for (key in ANDRII_KEYS) {
            val stats = ShippedBaselines.FOREHAND_ANDRII.metricStats.getValue(key)
            val spread = BaselineRuleFactory.DEFAULT_CONSISTENCY_K_SIGMA * stats.std
            val expectedLow = stats.mean - spread
            val expectedHigh = stats.mean + spread
            val band = bands.getValue(key)
            assertTrue(
                kotlin.math.abs(band.start - expectedLow) < 0.02,
                "$key band.start=${band.start} must match mean-2sigma=$expectedLow (within rounding)"
            )
            assertTrue(
                kotlin.math.abs(band.endInclusive - expectedHigh) < 0.02,
                "$key band.endInclusive=${band.endInclusive} must match mean+2sigma=$expectedHigh (within rounding)"
            )
        }
    }

    @Test
    fun protocolBandsAreSaneAndOmitStrokeSpeed() {
        val b = ShippedBaselines.protocolDefaultBands()
        assertEquals(DrillMetrics.ALL_KEYS.toSet() - DrillMetrics.METRIC_STROKE_SPEED, b.keys)
        assertTrue(DrillMetrics.METRIC_ELBOW_ANGLE !in b.keys)
        for (k in CueSidePolicy.LOWER_ONLY) {
            assertEquals(Double.POSITIVE_INFINITY, b.getValue(k).endInclusive, "$k open max")
        }
        for ((k, r) in b) assertTrue(r.start < r.endInclusive, "$k min<max")
        assertEquals(97.0..148.0, b.getValue(DrillMetrics.METRIC_KNEE_BEND))
        assertEquals(-1.0..23.0, b.getValue(DrillMetrics.METRIC_TORSO_LEAN))
        assertEquals(50.0..125.0, b.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE))
        assertEquals(129.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WINDUP))
        assertEquals(10.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WORK))
        assertEquals(20.0..137.0, b.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D))
        assertEquals(27.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_SHOULDER_TURN))
    }

    @Test
    fun v7BandsAreKeptForTheMigration() {
        val b = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
        assertEquals(ShippedBaselines.protocolDefaultBands().keys, b.keys)
        assertEquals(122.0..143.0, b.getValue(DrillMetrics.METRIC_KNEE_BEND))
        assertEquals(16.0..40.0, b.getValue(DrillMetrics.METRIC_TORSO_LEAN))
        assertEquals(62.0..86.0, b.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE))
        assertEquals(150.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WINDUP))
        assertEquals(70.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WORK))
        assertEquals(68.88..88.10, b.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D))
        assertEquals(33.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_SHOULDER_TURN))
    }

    @Test
    fun bigSwingTopspinIsTheV7SetExceptTheElbowMinimumsAndNotTheLessonNorm() {
        assertEquals(
            ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7 + mapOf(
                DrillMetrics.METRIC_ELBOW_WINDUP to 130.0..Double.POSITIVE_INFINITY,
                DrillMetrics.METRIC_ELBOW_WORK to 50.0..Double.POSITIVE_INFINITY,
            ),
            ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS
        )
        assertNotEquals(ShippedBaselines.protocolDefaultBands(), ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS)
    }

    @Test
    fun pooledDriveBandsKeepTheArmOpenAndLeaveOutShoulderSpeedAndShoulderTurn() {
        val b = ShippedBaselines.FOREHAND_DRIVE_BANDS
        assertEquals(
            setOf(
                DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK,
                DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D, DrillMetrics.METRIC_TORSO_LEAN,
                DrillMetrics.METRIC_KNEE_BEND,
            ),
            b.keys
        )
        assertEquals(154.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WINDUP))
        assertEquals(43.0..Double.POSITIVE_INFINITY, b.getValue(DrillMetrics.METRIC_ELBOW_WORK))
        assertEquals(95.0..118.0, b.getValue(DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D))
        assertEquals(8.0..27.0, b.getValue(DrillMetrics.METRIC_TORSO_LEAN))
        assertEquals(102.0..148.0, b.getValue(DrillMetrics.METRIC_KNEE_BEND))
    }

    @Test
    fun lowArmDriveBands() = assertDriveBands(
        ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS,
        shoulder = 54.0..73.0, knee = 121.0..138.0, finishElbow = 98.0..113.0, lean = 8.0..29.0,
        minWindup = 145.0, minWork = 40.0, minTurn = 17.0
    )

    @Test
    fun highArmDriveBands() = assertDriveBands(
        ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS,
        shoulder = 80.0..101.0, knee = 104.0..123.0, finishElbow = 104.0..118.0, lean = 14.0..21.0,
        minWindup = 156.0, minWork = 43.0, minTurn = 35.0
    )

    /** The upper arm is what separates the two drive drills, so those bands must not meet. */
    @Test
    fun theTwoDriveNormsDoNotOverlapAtTheShoulder() {
        val low = ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE)
        val high = ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE)
        assertTrue(low.endInclusive < high.start, "$low and $high overlap")
    }

    /** In topspin a folded elbow at the finish is a technique, not a mistake; only "too straight" cues. */
    @Test
    fun topspinNeverCuesAFoldedElbowAtTheFinishButStillAStraightOne() {
        val key = DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D
        val bands = ShippedBaselines.FOREHAND_TOPSPIN_BANDS
        fun cues(value: Double) = DrillFeedbackEngine.evaluateRep(
            mapOf(key to value),
            BandBaselineSynthesizer.fromBands(bands),
            BaselineRuleFactory.applyRangeOverrides(emptyList(), bands)
        )
        assertTrue(cues(70.0).isEmpty(), "${cues(70.0)}")
        assertEquals(listOf(CueDirection.TOO_HIGH), cues(145.0).map { it.direction })
    }

    private fun assertDriveBands(
        bands: Map<String, ClosedRange<Double>>,
        shoulder: ClosedRange<Double>,
        knee: ClosedRange<Double>,
        finishElbow: ClosedRange<Double>,
        lean: ClosedRange<Double>,
        minWindup: Double,
        minWork: Double,
        minTurn: Double
    ) {
        assertEquals(
            mapOf(
                DrillMetrics.METRIC_SHOULDER_ANGLE to shoulder,
                DrillMetrics.METRIC_KNEE_BEND to knee,
                DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D to finishElbow,
                DrillMetrics.METRIC_TORSO_LEAN to lean,
                DrillMetrics.METRIC_ELBOW_WINDUP to minWindup..Double.POSITIVE_INFINITY,
                DrillMetrics.METRIC_ELBOW_WORK to minWork..Double.POSITIVE_INFINITY,
                DrillMetrics.METRIC_SHOULDER_TURN to minTurn..Double.POSITIVE_INFINITY,
            ),
            bands
        )
    }

    @Test
    fun protocolBandsGoWithWholeStrokeSampling() {
        val profile = MovementProfile.forKey(ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE)
        assertEquals(PostureSampling.WHOLE_STROKE, profile.postureSampling)
        assertEquals(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, profile.hipTravelMaxTorso)
    }
}
