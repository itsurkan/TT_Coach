package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.SignalMath
import com.ttcoachai.shared.models.Stroke2D

/**
 * Minimal stroke/non-stroke discrimination (DESIGN_LIMITATIONS L-03): keeps only
 * strokes whose peak speed AND duration lie within [median/BAND, median×BAND] of
 * the session's medians. Ball pickups and hand wipes are slower than drill strokes;
 * walking is longer — both fall outside the dominant cluster. Below
 * [MIN_STROKES_TO_FILTER] there is no cluster to trust, so input passes through.
 * Direction-based recovery-swing removal happens BEFORE this (ForwardStrokeFilter),
 * so the medians here describe forward strokes only.
 */
object RepFilter {

    const val MIN_STROKES_TO_FILTER = 4
    const val SPEED_BAND = 2.0f
    const val DURATION_BAND = 2.0f

    /**
     * Banding reference medians. [medianDurationFrames] null = band on speed only (the live
     * session: a stroke's duration is observation-time dependent there — see
     * [LiveSessionRepEvidence] — so it cannot be compared against a running median).
     */
    class Reference(val medianPeakSpeed: Float, val medianDurationFrames: Float? = null)

    /** Median-based [Reference] of [strokes] — the batch definition (speed AND duration). */
    fun referenceOf(strokes: List<Stroke2D>): Reference =
        Reference(SignalMath.median(strokes.map { it.peakSpeed }), SignalMath.median(strokes.map(::durationFrames)))

    private fun durationFrames(s: Stroke2D): Float = (s.endFrame - s.startFrame).toFloat()

    /**
     * @param reference when non-null, band against THIS reference (live: running session median,
     * valid even when [strokes] holds fewer than [MIN_STROKES_TO_FILTER]); null keeps the
     * original behaviour (medians of [strokes] themselves, pass-through below the minimum).
     */
    fun filter(strokes: List<Stroke2D>, reference: Reference? = null): List<Stroke2D> {
        val ref = reference ?: run {
            if (strokes.size < MIN_STROKES_TO_FILTER) return strokes
            referenceOf(strokes)
        }
        val medSpeed = ref.medianPeakSpeed
        val medDur = ref.medianDurationFrames
        return strokes.filter { s ->
            val speedOk = s.peakSpeed >= medSpeed / SPEED_BAND && s.peakSpeed <= medSpeed * SPEED_BAND
            val dur = durationFrames(s)
            val durOk = medDur == null || (dur >= medDur / DURATION_BAND && dur <= medDur * DURATION_BAND)
            speedOk && durOk
        }
    }
}
