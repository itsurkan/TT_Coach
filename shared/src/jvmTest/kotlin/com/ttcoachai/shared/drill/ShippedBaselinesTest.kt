package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRuleFactory
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun lowStanceTopspinIsTheDefault() {
        assertEquals(ShippedBaselines.FOREHAND_TOPSPIN_LOW_STANCE_BANDS, ShippedBaselines.protocolDefaultBands())
    }

    @Test
    fun lowStanceTopspinBands() = assertBands(
        ShippedBaselines.FOREHAND_TOPSPIN_LOW_STANCE_BANDS,
        shoulder = 89.0..100.0, knee = 103.0..120.0, finishElbow = 99.0..112.0, lean = 7.0..18.0,
        minWindup = 169.0, minWork = 60.0, minTurn = 59.0
    )

    @Test
    fun shortSwingTopspinBands() = assertBands(
        ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS,
        shoulder = 78.0..85.0, knee = 133.0..140.0, finishElbow = 110.0..122.0, lean = 2.0..9.0,
        minWindup = 149.0, minWork = 25.0, minTurn = 38.0
    )

    @Test
    fun bigSwingTopspinBands() = assertBands(
        ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS,
        shoulder = 63.0..76.0, knee = 126.0..137.0, finishElbow = 70.0..79.0, lean = 35.0..42.0,
        minWindup = 133.0, minWork = 57.0, minTurn = 51.0
    )

    /** Two drills from two lessons: the legs set them apart. */
    @Test
    fun theTwoTopspinLessonNormsDoNotOverlapAtTheKnee() {
        val low = ShippedBaselines.FOREHAND_TOPSPIN_LOW_STANCE_BANDS.getValue(DrillMetrics.METRIC_KNEE_BEND)
        val short = ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS.getValue(DrillMetrics.METRIC_KNEE_BEND)
        assertTrue(low.endInclusive < short.start, "$low and $short overlap")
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
    fun lowArmDriveBands() = assertBands(
        ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS,
        shoulder = 62.0..70.0, knee = 124.0..138.0, finishElbow = 102.0..109.0, lean = 15.0..22.0,
        minWindup = 152.0, minWork = 49.0, minTurn = 32.0
    )

    @Test
    fun highArmDriveBands() = assertBands(
        ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS,
        shoulder = 86.0..94.0, knee = 111.0..118.0, finishElbow = 107.0..113.0, lean = 13.0..20.0,
        minWindup = 159.0, minWork = 49.0, minTurn = 51.0
    )

    /** The upper arm is what separates the two drive drills, so those bands must not meet. */
    @Test
    fun theTwoDriveNormsDoNotOverlapAtTheShoulder() {
        val low = ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE)
        val high = ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS.getValue(DrillMetrics.METRIC_SHOULDER_ANGLE)
        assertTrue(low.endInclusive < high.start, "$low and $high overlap")
    }

    private fun assertBands(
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
