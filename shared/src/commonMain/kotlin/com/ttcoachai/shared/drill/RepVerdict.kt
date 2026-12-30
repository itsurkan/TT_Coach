package com.ttcoachai.shared.drill

/**
 * Per-rep verdict — the ONE definition behind Session Review accuracy, the clean/error tile,
 * the rep carousel and the recent-reps strip.
 *
 * - [EXCLUDED]: the rep was not judged (camera placement, per-rep yaw or head check, or a stroke
 *   used to learn the own-stroke norm, see [SamePlaceNorm]).
 *   Never part of any accuracy denominator.
 * - [CLEAN]: no GENERATED cue on a precise-degree or hand-height metric. Stroke speed and body
 *   rotation cues never make a rep an error.
 * - [FLAGGED]: at least one generated cue on a precise-degree or hand-height metric (hand heights
 *   are spoken without numbers but are real faults).
 */
enum class RepState { EXCLUDED, CLEAN, FLAGGED }

/**
 * [generatedCues] = every cue generated for the rep after the user's chip filter, BEFORE
 * cadence selection (so a rep is not "clean" merely because cadence stayed silent).
 */
fun classify(
    placementOk: Boolean,
    generatedCues: List<FeedbackCue>,
    /** True for a stroke with [RepEvent.learning] set. */
    isLearning: Boolean = false
): RepState = when {
    !placementOk || isLearning -> RepState.EXCLUDED
    generatedCues.any {
        it.metricKey in DrillMetrics.HAND_HEIGHT_KEYS ||
            MetricPrecisionPolicy.precisionFor(it.metricKey) == MetricPrecision.PRECISE_DEGREES
    } -> RepState.FLAGGED
    else -> RepState.CLEAN
}
