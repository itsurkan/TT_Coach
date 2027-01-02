package com.ttcoachai.util

import com.ttcoachai.shared.drill.DrillMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JSON parsing tests for [PerPhaseTargetsCodec] — no Android dependency, plain JUnit.
 */
class PerPhaseTargetsCodecTest {

    @Test
    fun blankJsonYieldsEmptyMap() {
        assertTrue(PerPhaseTargetsCodec.parse("").isEmpty())
        assertTrue(PerPhaseTargetsCodec.parse("   ").isEmpty())
    }

    @Test
    fun malformedJsonYieldsEmptyMap() {
        assertTrue(PerPhaseTargetsCodec.parse("{not json").isEmpty())
    }

    @Test
    fun legacyKneesStrikeKeyMapsToKneeBendMetricKey() {
        val parsed = PerPhaseTargetsCodec.parse("""{"knees · strike":[110,130]}""")
        assertEquals(110f to 130f, parsed[DrillMetrics.METRIC_KNEE_BEND])
        assertTrue(PerPhaseTargetsCodec.KEY_KNEES_STRIKE !in parsed)
    }

    @Test
    fun legacyTorsoStrikeKeyMapsToTorsoLeanMetricKey() {
        val parsed = PerPhaseTargetsCodec.parse("""{"torso tilt · strike":[25,45]}""")
        assertEquals(25f to 45f, parsed[DrillMetrics.METRIC_TORSO_LEAN])
    }

    @Test
    fun newDirectMetricKeysDecodeUnchanged() {
        val parsed = PerPhaseTargetsCodec.parse(
            """{"knee_bend":[140,165],"stroke_speed":[0.9,1.3]}"""
        )
        assertEquals(140f to 165f, parsed[DrillMetrics.METRIC_KNEE_BEND])
        assertEquals(0.9f to 1.3f, parsed[DrillMetrics.METRIC_STROKE_SPEED])
    }

    @Test
    fun staleElbowAngleKeyIsPassedThroughNotRemapped() {
        val parsed = PerPhaseTargetsCodec.parse("""{"elbow_angle":[35,70]}""")
        assertEquals(setOf("elbow_angle"), parsed.keys)
        assertEquals(35f to 70f, parsed["elbow_angle"])
    }

    @Test
    fun openMaxRoundTripsAsJsonNull() {
        val encoded = PerPhaseTargetsCodec.encode(
            mapOf(DrillMetrics.METRIC_ELBOW_WINDUP to (150f to Float.POSITIVE_INFINITY))
        )
        val arr = org.json.JSONObject(encoded).getJSONArray("elbow_windup")
        assertEquals(150.0, arr.getDouble(0), 1e-9)
        assertTrue(arr.isNull(1))
        val parsed = PerPhaseTargetsCodec.parse(encoded)
        assertEquals(150f to Float.POSITIVE_INFINITY, parsed[DrillMetrics.METRIC_ELBOW_WINDUP])
    }

    @Test
    fun nullMaxOnNonLowerOnlyKeyIsDropped() {
        val parsed = PerPhaseTargetsCodec.parse("""{"knee_bend":[140,null],"elbow_work":[70,null]}""")
        assertTrue(DrillMetrics.METRIC_KNEE_BEND !in parsed)
        assertEquals(70f to Float.POSITIVE_INFINITY, parsed[DrillMetrics.METRIC_ELBOW_WORK])
    }

    @Test
    fun oldCoilRatioBandIsDropped() {
        // It was a width ratio (about 1.3) and must never be read as degrees of shoulder turn.
        val parsed = PerPhaseTargetsCodec.parse("""{"coil_ratio":[0.9,1.4],"knee_bend":[140,165]}""")
        assertEquals(setOf(DrillMetrics.METRIC_KNEE_BEND), parsed.keys)
    }

    @Test
    fun shoulderTurnKeepsAnOpenMax() {
        val bands = mapOf(DrillMetrics.METRIC_SHOULDER_TURN to (40f to Float.POSITIVE_INFINITY))
        assertEquals(bands, PerPhaseTargetsCodec.parse(PerPhaseTargetsCodec.encode(bands)))
    }

    @Test
    fun builtInBandsRoundTripWithTheirOpenShoulderTurn() {
        val shipped = com.ttcoachai.shared.drill.ShippedBaselines
        for (set in listOf(
            shipped.FOREHAND_TOPSPIN_LOW_STANCE_BANDS,
            shipped.FOREHAND_TOPSPIN_SHORT_SWING_BANDS,
            shipped.FOREHAND_TOPSPIN_BIG_SWING_BANDS,
            shipped.FOREHAND_PROTOCOL_BANDS_V7,
            shipped.FOREHAND_DRIVE_LOW_ARM_BANDS,
            shipped.FOREHAND_DRIVE_HIGH_ARM_BANDS,
        )) {
            val bands = set.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
            val parsed = PerPhaseTargetsCodec.parse(PerPhaseTargetsCodec.encode(bands))
            assertEquals(bands, parsed)
            assertEquals(Float.POSITIVE_INFINITY, parsed.getValue(DrillMetrics.METRIC_SHOULDER_TURN).second)
        }
    }

    @Test
    fun decimalValuesSurviveRoundTrip() {
        val encoded = PerPhaseTargetsCodec.encode(mapOf(DrillMetrics.METRIC_STROKE_SPEED to (3.25f to 6.8f)))
        val parsed = PerPhaseTargetsCodec.parse(encoded)
        assertEquals(3.25f to 6.8f, parsed[DrillMetrics.METRIC_STROKE_SPEED])
    }

    @Test
    fun ignoresArraysShorterThanTwoElements() {
        val parsed = PerPhaseTargetsCodec.parse("""{"knees · strike":[110]}""")
        assertTrue(parsed.isEmpty())
    }

    @Test
    fun unrelatedKeysPassThroughGenerically() {
        val parsed = PerPhaseTargetsCodec.parse("""{"elbow · backswing":[80,100]}""")
        assertEquals(80f to 100f, parsed["elbow · backswing"])
    }

    @Test
    fun encodeEmptyMapYieldsEmptyString() {
        assertEquals("", PerPhaseTargetsCodec.encode(emptyMap()))
    }

    @Test
    fun encodeThenParseRoundTripsMultipleKeys() {
        val bands = mapOf(
            DrillMetrics.METRIC_KNEE_BEND to (106f to 134f),
            DrillMetrics.METRIC_SHOULDER_TURN to (0.95f to 1.28f)
        )
        val parsed = PerPhaseTargetsCodec.parse(PerPhaseTargetsCodec.encode(bands))
        assertEquals(bands, parsed)
    }
}
