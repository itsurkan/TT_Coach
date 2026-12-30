package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.SignalMath
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.abs

/**
 * Samples each coaching angle at its own SLOW key frame instead of the detector's wrist-speed
 * peak (where keypoints blur): WIND-UP ([StrokeKeyFrames.windupFrame]) for knee/torso/elbow_windup,
 * FINISH ([StrokeKeyFrames.finishFrame]) for shoulder/follow-through. With
 * [PostureSampling.WHOLE_STROKE], knee (front leg) and torso are instead the median over the whole
 * stroke, and are omitted if no stroke frame yields a value. ONE function feeds live,
 * calibration and batch paths (via [StrokeMetrics]). Keys are OMITTED when unmeasurable;
 * knee_bend also when fewer than [MIN_KNEE_COVERAGE_PERCENT] of its frames gave a value.
 *
 * Key-frame value = median over every frame whose REAL timestamp is within +-[KEY_FRAME_WINDOW_MS] of the key
 * frame's timestamp of the per-frame (score-gated, sanity-bounded) value; clamped to the frames
 * available. A time window (not a frame count) so 2-3 frame tracking spikes are rejected at any fps.
 */
object KeyFrameMetrics {

    /** Half-width of the key-frame sampling window, in ms of real timestamps. */
    const val KEY_FRAME_WINDOW_MS = 100L

    /** Below this share of frames with a seen leg, the few left do not describe the stroke's legs. */
    const val MIN_KNEE_COVERAGE_PERCENT = 60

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
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        postureSampling: PostureSampling = PostureSampling.WINDUP
    ): Map<String, Double> {
        if (frames.isEmpty()) return emptyMap()
        val windup = StrokeKeyFrames.windupFrame(stroke, frames, handedness, minScore).coerceIn(0, frames.lastIndex)
        val finish = StrokeKeyFrames.finishFrame(stroke, frames, handedness, xScale, minScore).coerceIn(0, frames.lastIndex)
        val atWindup = sampleAt(frames, windup, handedness, xScale, minScore, WINDUP_SPECS)
        val atFinish = sampleAt(frames, finish, handedness, xScale, minScore, FINISH_SPECS)

        val out = mutableMapOf<String, Double>()
        out.putAll(atWindup)
        out.putAll(atFinish)
        if (postureSampling == PostureSampling.WHOLE_STROKE) {
            // Never fall back to the wind-up value: against whole-stroke bands it would cue wrongly.
            out.remove(DrillMetrics.METRIC_KNEE_BEND)
            out.remove(DrillMetrics.METRIC_TORSO_LEAN)
            out.putAll(sampleStroke(frames, stroke, handedness, xScale, minScore, listOf(torsoSpec())))
            out.putAll(sampleStroke(frames, stroke, opposite(handedness), xScale, minScore, listOf(kneeSpec())))
        }
        val elbowW = atWindup[DrillMetrics.METRIC_ELBOW_WINDUP]
        val elbowF = atFinish[DrillMetrics.METRIC_FOLLOW_THROUGH_ANGLE_2D]
        if (elbowW != null && elbowF != null) out[DrillMetrics.METRIC_ELBOW_WORK] = elbowW - elbowF
        return out
    }

    private fun opposite(handedness: Handedness) =
        if (handedness == Handedness.RIGHT) Handedness.LEFT else Handedness.RIGHT

    private fun sampleStroke(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        xScale: Float,
        minScore: Float,
        specs: List<MetricSpec>
    ): Map<String, Double> {
        val range = stroke.startFrame.coerceAtLeast(0)..stroke.endFrame.coerceAtMost(frames.lastIndex)
        return medians(range.map { frames[it] }, handedness, xScale, minScore, specs)
    }

    private fun sampleAt(
        frames: List<PoseFrame2D>,
        frame: Int,
        handedness: Handedness,
        xScale: Float,
        minScore: Float,
        specs: List<MetricSpec>
    ): Map<String, Double> {
        val ts = frames[frame].timestampMs
        val window = frames.filter { abs(it.timestampMs - ts) <= KEY_FRAME_WINDOW_MS }
        return medians(window, handedness, xScale, minScore, specs)
    }

    private fun medians(
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        xScale: Float,
        minScore: Float,
        specs: List<MetricSpec>
    ): Map<String, Double> {
        val byKey = mutableMapOf<String, MutableList<Double>>()
        for (frame in frames) {
            for ((k, v) in MovementMetrics.extractAtFrame(frame, handedness, xScale, specs, minScore)) {
                byKey.getOrPut(k) { mutableListOf() }.add(v)
            }
        }
        byKey[DrillMetrics.METRIC_KNEE_BEND]?.let {
            if (it.size * 100 < frames.size * MIN_KNEE_COVERAGE_PERCENT) byKey.remove(DrillMetrics.METRIC_KNEE_BEND)
        }
        return byKey.mapValues { (_, v) -> SignalMath.median(v) }
    }
}
