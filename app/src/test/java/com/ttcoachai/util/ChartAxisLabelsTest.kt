package com.ttcoachai.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartAxisLabelsTest {
    @Test fun shortSessionIsLabelledInSeconds() {
        val a = ChartAxisLabels.forDuration(23)
        assertTrue(a.inSeconds); assertEquals(11, a.mid); assertEquals(23, a.end)
    }

    @Test fun boundaryAtTwoMinutesSwitchesToMinutes() {
        assertTrue(ChartAxisLabels.forDuration(119).inSeconds)
        val a = ChartAxisLabels.forDuration(120)
        assertFalse(a.inSeconds); assertEquals(1, a.mid); assertEquals(2, a.end)
    }

    @Test fun longSessionUsesWholeMinutes() {
        val a = ChartAxisLabels.forDuration(12 * 60 + 40L)
        assertFalse(a.inSeconds); assertEquals(6, a.mid); assertEquals(12, a.end)
    }

    @Test fun negativeDurationClampsToZero() {
        val a = ChartAxisLabels.forDuration(-5)
        assertTrue(a.inSeconds); assertEquals(0, a.end)
    }
}
