package com.ttcoachai.util

/**
 * Pure x-axis label values for the "Accuracy through session" chart. Sessions shorter than
 * [SECONDS_BELOW] seconds are labelled in seconds (a 23 s session read "0 min 0 min 0 min"),
 * longer ones in whole minutes.
 */
object ChartAxisLabels {
    const val SECONDS_BELOW = 120L

    data class Axis(val inSeconds: Boolean, val mid: Int, val end: Int)

    fun forDuration(durationSeconds: Long): Axis {
        val d = durationSeconds.coerceAtLeast(0L)
        return if (d < SECONDS_BELOW) Axis(true, (d / 2).toInt(), d.toInt())
        else Axis(false, (d / 60 / 2).toInt(), (d / 60).toInt())
    }
}
