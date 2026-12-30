package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D

/** The single per-stroke metric computation shared by live, calibration and batch paths. */
object StrokeMetrics {
    fun compute(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        intervalMs: Long,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        postureSampling: PostureSampling = PostureSampling.WINDUP
    ): Map<String, Double> =
        KeyFrameMetrics.extract(frames, stroke, handedness, xScale, intervalMs, minScore, postureSampling) +
            DerivedMetrics.merge(frames, stroke, handedness, xScale, intervalMs, minScore)
}
