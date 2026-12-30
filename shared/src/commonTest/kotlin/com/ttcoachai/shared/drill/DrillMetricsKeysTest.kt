package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Guards the PEAK/DERIVED/ALL key-grouping introduced alongside the three new
 * derived metric keys (follow_through_angle_2d, stroke_speed, shoulder_turn).
 * shoulder_tilt is dropped from the peak/ALL key set (still a defined constant,
 * still used by AngleCalculations2D/VoicePresetCatalog/CoreMessageTemplates —
 * just no longer part of the peak-extracted spec set).
 */
class DrillMetricsKeysTest {

    @Test
    fun allKeysIsKeyframeKeysPlusDerivedKeys() {
        assertEquals(DrillMetrics.KEYFRAME_KEYS + DrillMetrics.DERIVED_KEYS, DrillMetrics.ALL_KEYS)
        assertEquals(8, DrillMetrics.ALL_KEYS.size)
        assertFalse(DrillMetrics.METRIC_ELBOW_ANGLE in DrillMetrics.ALL_KEYS)
    }

    @Test
    fun peakKeysHasFourEntries() {
        assertEquals(4, DrillMetrics.PEAK_KEYS.size)
    }

    @Test
    fun derivedKeysAreSpeedAndShoulderTurn() {
        assertEquals(
            listOf(
                DrillMetrics.METRIC_STROKE_SPEED,
                DrillMetrics.METRIC_SHOULDER_TURN
            ),
            DrillMetrics.DERIVED_KEYS
        )
    }

    @Test
    fun shoulderTiltIsNotInAllKeys() {
        assertFalse(DrillMetrics.ALL_KEYS.contains(DrillMetrics.METRIC_SHOULDER_TILT))
    }
}
