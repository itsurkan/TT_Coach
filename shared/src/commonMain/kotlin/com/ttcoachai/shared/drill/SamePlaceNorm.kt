package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import kotlin.math.abs
import kotlin.math.floor

/**
 * The player's own norm from one camera position: the median of their first [NEEDED] strokes from
 * that view, kept separately per [CameraView]. It means "keep doing your stroke", not "do the
 * lesson's stroke". Not thread-safe: call from one thread.
 */
class SamePlaceNorm {

    sealed class Result {
        /** This stroke was used to learn the norm and is not judged. */
        data class Learning(val collected: Int, val needed: Int) : Result()
        data class Judged(val cues: List<FeedbackCue>) : Result()
    }

    private class Place {
        val strokes = mutableListOf<Map<String, Double>>()
        val angles = mutableListOf<Float>()
        /** Per usable metric; null while learning. */
        var norm: Map<String, Double>? = null
        var normAngle = 0f
        val recentAngles = mutableListOf<Float>()
    }

    private val places = mutableMapOf<CameraView, Place>()

    fun offer(view: CameraView, angleDeg: Float, metrics: Map<String, Double>): Result {
        val rules = ViewCuePolicy.samePlaceRules(view)
        if (rules.isEmpty()) return Result.Judged(emptyList())

        var place = places.getOrPut(view) { Place() }
        if (place.norm != null) {
            place.recentAngles += angleDeg
            if (place.recentAngles.size > DRIFT_STROKES) place.recentAngles.removeAt(0)
            val moved = place.recentAngles.size == DRIFT_STROKES &&
                abs(median(place.recentAngles) - place.normAngle) > MAX_DRIFT_DEG
            if (moved) place = Place().also { places[view] = it }
        }
        place.norm?.let { return Result.Judged(judge(metrics, it, rules)) }

        place.strokes += metrics
        place.angles += angleDeg
        val collected = place.strokes.size
        if (collected >= NEEDED) learn(view, place, rules)
        return Result.Learning(collected, NEEDED)
    }

    fun reset() = places.clear()

    private fun learn(view: CameraView, place: Place, rules: Map<String, SamePlaceRule>) {
        val norm = mutableMapOf<String, Double>()
        for ((key, rule) in rules) {
            val values = place.strokes.mapNotNull { it[key] }.sorted()
            if (values.size < MIN_VALUES) continue
            if (percentile(values, 0.8) - percentile(values, 0.2) <= rule.tolerance) {
                norm[key] = percentile(values, 0.5)
            }
        }
        if (norm.isEmpty()) {
            places.remove(view) // nothing steady enough: collect again
        } else {
            place.norm = norm
            place.normAngle = median(place.angles)
        }
    }

    private fun judge(
        metrics: Map<String, Double>,
        norm: Map<String, Double>,
        rules: Map<String, SamePlaceRule>
    ): List<FeedbackCue> = norm.mapNotNull { (key, usual) ->
        val value = metrics[key] ?: return@mapNotNull null
        val rule = rules.getValue(key)
        val delta = value - usual
        val direction = if (delta > 0) CueDirection.TOO_HIGH else CueDirection.TOO_LOW
        if (abs(delta) <= rule.tolerance || direction !in rule.directions) return@mapNotNull null
        // Qualitative always: degrees measured from these sides are not true angles.
        FeedbackCue(key, direction, delta, abs(delta) / rule.tolerance, MetricPrecision.QUALITATIVE)
    }.sortedByDescending { it.severity }

    /** Linear interpolation between order statistics (numpy.percentile default). */
    private fun percentile(sorted: List<Double>, p: Double): Double {
        val position = (sorted.size - 1) * p
        val low = floor(position).toInt()
        val high = minOf(low + 1, sorted.size - 1)
        return sorted[low] + (position - low) * (sorted[high] - sorted[low])
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2f
    }

    private companion object {
        const val NEEDED = 6
        const val MIN_VALUES = 5
        const val DRIFT_STROKES = 3
        const val MAX_DRIFT_DEG = 15f
    }
}
