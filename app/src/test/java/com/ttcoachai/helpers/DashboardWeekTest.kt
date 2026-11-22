package com.ttcoachai.helpers

import com.ttcoachai.models.TrainingSession
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class DashboardWeekTest {
    private val tz = TimeZone.getTimeZone("UTC")

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
        Calendar.getInstance(tz).apply { clear(); set(y, m - 1, d, h, min, 0) }.timeInMillis

    private fun s(start: Long, strokes: Int = 10) = TrainingSession(
        id = "s$start", startTime = start, strokeCount = strokes
    )

    // 2026-11-22 is a Sunday; week = Mon 2026-11-16 .. Sun 2026-11-22.
    private val now = at(2026, 11, 22, 12)

    private val sessions = listOf(
        s(at(2026, 11, 16, 0, 0), 10),   // Mon 00:00 in
        s(at(2026, 11, 22, 23, 59), 20), // Sun 23:59 in
        s(at(2026, 11, 15, 12), 99),     // previous Sun out
        s(at(2026, 11, 23, 0, 0), 99)    // next Mon out
    )

    @Test
    fun weekWindow_countsOnlySessionsInWeek() {
        val w = WeekWindow.of(now, tz)
        assertEquals(2, w.countInWeek(sessions))
        assertEquals(6, w.todayDowIndex)
    }

    @Test
    fun weekWindow_barsScaledByBusiestDay() {
        val bars = WeekWindow.of(now, tz).bars(sessions)
        assertEquals(0.5f, bars[0], 0.001f)
        assertEquals(1f, bars[6], 0.001f)
        assertEquals(0f, bars[3], 0.001f)
    }

    @Test
    fun zeroStrokeDay_showsMinimumNotFull() {
        val bars = WeekWindow.of(now, tz).bars(listOf(s(at(2026, 11, 18, 9), 0)))
        assertEquals(WeekWindow.MIN_VISIBLE_BAR, bars[2], 0.001f)
    }

    @Test
    fun zeroStrokeDayNextTo100StrokeDay_showsMinimum() {
        val bars = WeekWindow.of(now, tz).bars(listOf(s(at(2026, 11, 17, 9), 0), s(at(2026, 11, 18, 9), 100)))
        assertEquals(WeekWindow.MIN_VISIBLE_BAR, bars[1], 0.001f)
        assertEquals(1f, bars[2], 0.001f)
    }

    @Test
    fun noSessionDay_isZero() {
        val bars = WeekWindow.of(now, tz).bars(listOf(s(at(2026, 11, 18, 9), 100)))
        assertEquals(0f, bars[0], 0.001f)
    }

    @Test
    fun goalFromSettings_coercedToAtLeastOne() {
        assertEquals(4, DashboardGoal.normalize(4))
        assertEquals(1, DashboardGoal.normalize(0))
    }
}
