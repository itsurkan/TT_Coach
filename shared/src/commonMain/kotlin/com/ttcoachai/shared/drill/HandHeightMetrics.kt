package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import kotlin.math.hypot

/**
 * Height of the hitting hand in torso lengths, measurable from any camera side:
 * `finish_height` = hand above the shoulders at its highest point after the wrist-speed peak,
 * `start_height` = hand above the hips (negative = below) at its lowest point before the peak.
 * A key is omitted when it cannot be measured.
 *
 * NOT part of [StrokeMetrics.compute]: they would change the calibration's 2 sigma exclusion.
 */
object HandHeightMetrics {

    private const val LEAD_MS = 150L
    private const val TAIL_MS = 250L
    private const val PEAK_OVERLAP_MS = 30L
    private const val MIN_TORSO_FRAMES = 5
    private const val MIN_ARM_FRAMES = 2
    private const val MIN_TORSO_LEN = 0.03f

    private class Sample(val timestampMs: Long, val shoulderY: Float, val hipY: Float, val torso: Float, val keypoints: List<Keypoint2D>)

    fun compute(
        frames: List<PoseFrame2D>,
        stroke: Stroke2D,
        handedness: Handedness,
        aspectRatio: Float,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE
    ): Map<String, Double> {
        val from = frames[stroke.startFrame].timestampMs - LEAD_MS
        val until = frames[stroke.endFrame].timestampMs + TAIL_MS
        val peakMs = frames[stroke.peakFrame].timestampMs
        val samples = frames.asSequence()
            .filter { it.timestampMs in from..until }
            .mapNotNull { sample(it, aspectRatio, minScore) }
            .toList()
        if (samples.size < MIN_TORSO_FRAMES) return emptyMap()
        val torso = median(samples.map { it.torso })
        if (torso < MIN_TORSO_LEN) return emptyMap()

        val right = handedness == Handedness.RIGHT
        val wrist = if (right) Coco17.RIGHT_WRIST else Coco17.LEFT_WRIST
        val elbow = if (right) Coco17.RIGHT_ELBOW else Coco17.LEFT_ELBOW
        val arm = samples.filter {
            val w = it.keypoints.getOrNull(wrist)
            val e = it.keypoints.getOrNull(elbow)
            w != null && e != null && w.score >= minScore && e.score >= minScore
        }
        val before = arm.filter { it.timestampMs <= peakMs }
        val after = arm.filter { it.timestampMs >= peakMs - PEAK_OVERLAP_MS }

        val result = mutableMapOf<String, Double>()
        // y grows downwards: the highest hand has the smallest y.
        if (after.size >= MIN_ARM_FRAMES) {
            val top = after.minBy { it.keypoints[wrist].y }
            result[DrillMetrics.METRIC_FINISH_HEIGHT] = ((top.shoulderY - top.keypoints[wrist].y) / torso).toDouble()
        }
        if (before.size >= MIN_ARM_FRAMES) {
            val bottom = before.maxBy { it.keypoints[wrist].y }
            result[DrillMetrics.METRIC_START_HEIGHT] = ((bottom.hipY - bottom.keypoints[wrist].y) / torso).toDouble()
        }
        return result
    }

    private fun sample(frame: PoseFrame2D, aspectRatio: Float, minScore: Float): Sample? {
        fun scored(i: Int) = frame.keypoints.getOrNull(i)?.takeIf { it.score >= minScore }
        val ls = scored(Coco17.LEFT_SHOULDER) ?: return null
        val rs = scored(Coco17.RIGHT_SHOULDER) ?: return null
        val lh = scored(Coco17.LEFT_HIP) ?: return null
        val rh = scored(Coco17.RIGHT_HIP) ?: return null
        val shoulderY = (ls.y + rs.y) / 2f
        val hipY = (lh.y + rh.y) / 2f
        val torso = hypot(((ls.x + rs.x) / 2f - (lh.x + rh.x) / 2f) * aspectRatio, shoulderY - hipY)
        return Sample(frame.timestampMs, shoulderY, hipY, torso, frame.keypoints)
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2f
    }
}
