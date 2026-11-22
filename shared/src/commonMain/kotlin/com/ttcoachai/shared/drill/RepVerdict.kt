package com.ttcoachai.shared.drill

/**
 * Per-rep verdict — the ONE definition behind Session Review accuracy, the clean/error tile,
 * the rep carousel and the recent-reps strip.
 *
 * - [EXCLUDED]: the rep was not judged (camera not side-on at emit / per-rep yaw gate).
 *   Never part of any accuracy denominator.
 * - [CLEAN]: no GENERATED cue on a precise-degree metric. Qualitative cues (stroke speed,
 *   body rotation) never make a rep an error.
 * - [FLAGGED]: at least one generated precise-degree cue.
 */
enum class RepState { EXCLUDED, CLEAN, FLAGGED }

/**
 * [generatedCues] = every cue generated for the rep after the user's chip filter, BEFORE
 * cadence selection (so a rep is not "clean" merely because cadence stayed silent).
 */
fun classify(placementOk: Boolean, generatedCues: List<FeedbackCue>): RepState = when {
    !placementOk -> RepState.EXCLUDED
    generatedCues.any { MetricPrecisionPolicy.precisionFor(it.metricKey) == MetricPrecision.PRECISE_DEGREES } ->
        RepState.FLAGGED
    else -> RepState.CLEAN
}
