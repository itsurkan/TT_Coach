package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.PoseSequence2D

/**
 * The ONE definition of "frame interval" for the rep-detection pipeline. Every ms window in
 * `MovementDetector` / metric extraction is converted to frames with this value, so live, the
 * recorder header, calibration and replay must all derive it the same way: the MEDIAN of
 * consecutive timestamp deltas — robust to dropped-frame gaps (the MEAN is inflated by them:
 * 44/47 ms vs the 34 ms the live session used, which made batch find different strokes than
 * live — 2026-11-22b root cause).
 */
object FrameInterval {

    /** Fallback when there are fewer than two frames to measure. */
    const val DEFAULT_MS = 33L

    /** Median of [deltas] (even count → average of the two middles), clamped to >= 1 ms. */
    fun medianOfDeltas(deltas: List<Long>): Long {
        if (deltas.isEmpty()) return DEFAULT_MS
        val sorted = deltas.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        return median.coerceAtLeast(1L)
    }

    /** Median consecutive-timestamp delta of [frames]; [DEFAULT_MS] below two frames. */
    fun median(frames: List<PoseFrame2D>): Long {
        if (frames.size < 2) return DEFAULT_MS
        val deltas = ArrayList<Long>(frames.size - 1)
        for (i in 1 until frames.size) deltas.add(frames[i].timestampMs - frames[i - 1].timestampMs)
        return medianOfDeltas(deltas)
    }
}

/**
 * Interval every batch entry point (detection, metric windows, phase durations) must use: the
 * median of the sequence's ACTUAL timestamps, never the header `intervalMs` (a recorder's header
 * was the dropped-frame-inflated mean). Fixed-rate fixtures give the same value as their header.
 */
val PoseSequence2D.frameIntervalMs: Long get() = FrameInterval.median(frames)
