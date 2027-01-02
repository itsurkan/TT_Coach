package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView

/**
 * Tells that the player's legs are not in the picture although the drill needs them: [STROKES_TO_REPORT] side
 * strokes in a row without `knee_bend`. One side stroke with it clears at once. Only strokes seen from the side
 * (or before a view verdict) count; legs are not judged from other views or when the drill does not want them.
 */
class LegsNotSeenTracker {

    private var missing = 0

    val legsNotSeen: Boolean get() = missing >= STROKES_TO_REPORT

    /** Feeds one emitted stroke, excluded ones included; returns [legsNotSeen]. */
    fun onRep(rep: RepEvent, kneeWanted: Boolean): Boolean {
        val judged = kneeWanted && (rep.cameraView == null || rep.cameraView == CameraView.SIDE)
        missing = if (judged && DrillMetrics.METRIC_KNEE_BEND !in rep.metrics) {
            minOf(missing + 1, STROKES_TO_REPORT)
        } else {
            0
        }
        return legsNotSeen
    }

    fun reset() {
        missing = 0
    }

    private companion object {
        const val STROKES_TO_REPORT = 2
    }
}
