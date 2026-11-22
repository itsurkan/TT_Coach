package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.SignalMath
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D

/**
 * Samples each coaching angle at its own SLOW key frame instead of the detector's wrist-speed
 * peak (where keypoints blur): WIND-UP ([StrokeKeyFrames.windupFrame]) for knee/torso/elbow_windup,
 * FINISH ([StrokeKeyFrames.finishFrame]) for shoulder/follow-through. ONE function feeds live,
 * calibration and batch paths (via [StrokeMetrics]). Keys are OMITTED when unmeasurable.
 *
 * Value = median over the key frame +-1 frame of the per-frame (score-gated, sanity-bounded) value.
 */
object KeyFrameMetrics {

    private val WINDUP_SPECS = listOf(CoreMetricSpecs.ELBOW_WINDUP, kneeSpec(), torsoSpec())
    private val FINISH_SPECS = listOf(shoulderSpec(), CoreMetricSpecs.FOLLOW_THROUGH)

    private fun spec(key: String) = CoreMetricSpecs.ALL.first { it.key == key }
    private fun kneeSpec() = spec(DrillMetrics.METRIC_KNEE_BEND)
    private fun torsoSpec() = spec(DrillMetrics.METRIC_TORSO_LEAN)
    private fun shoulderSpec() = spec(DrillMetrics.METRIC_SHOULDER_ANGLE)

    fun extract(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        intervalMs: Long,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): Map<String, Double> {
        if (frames.isEmpty()) return emptyMap()
        val windup = StrokeKeyFrames.windupFrame(stroke, frames, handedness, minScore).coerceIn(0, frames.lastIndex)
        val finish = StrokeKeyFrames.finishFrame(stroke, frames, handedness, xScale, minScore).coerceIn(0, frames.lastIndex)
        val atWindup = sampleAt(frames, windup, handedness, xScale, minScore, WINDUP_SPECS)
        val atFinish = sampleAt(frames, finish, handedness, xScale, minScore, FINISH_SPECS)

        val out = mutableMapOf<String, Double>()
        out.putAll(atWindup)
        out.putAll(atFinish)
        val elbowW = atWindup[DrillMetrics.METRIC_ELBOW_WINDUP]
        val elbowF = atFinish[DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D]
        if (elbowW != null && elbowF != null) out[DrillMetrics.METRIC_ELBOW_WORK] = elbowW - elbowF
        return out
    }

    private fun sampleAt(
        frames: List<PoseFrame2D>,
        frame: Int,
        handedness: Handedness,
        xScale: Float,
        minScore: Float,
        specs: List<MetricSpec>
    ): Map<String, Double> {
        val byKey = mutableMapOf<String, MutableList<Double>>()
        for (i in maxOf(0, frame - 1)..minOf(frames.lastIndex, frame + 1)) {
            for ((k, v) in MovementMetrics.extractAtFrame(frames[i], handedness, xScale, specs, minScore)) {
                byKey.getOrPut(k) { mutableListOf() }.add(v)
            }
        }
        return byKey.mapValues { (_, v) -> SignalMath.median(v) }
    }
}
