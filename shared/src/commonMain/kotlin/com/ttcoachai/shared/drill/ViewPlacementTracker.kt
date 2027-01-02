package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D

/** What the app knows about the camera position. */
enum class ViewStatus { UNKNOWN, SIDE, FRONT_45, FRONT, BEHIND }

/**
 * Camera side ([CameraViewMonitor]) and the start gate in one place. The session starts once a view
 * with cues ([hasCues]) held for `holdMs`, or on [bypass]. The camera side stays provisional after
 * that until strokes confirm it (see [CameraViewMonitor]). Not thread-safe: call from one thread.
 */
class ViewPlacementTracker(
    aspectRatio: Float,
    handedness: Handedness,
    holdMs: Long = 1500L,
    /** Whether the drill can cue anything from that view; read on every call, may change mid-session. */
    private val hasCues: (CameraView) -> Boolean = { view -> ViewCuePolicy.hasCues(view) { true } }
) {
    private val viewMonitor = CameraViewMonitor(aspectRatio, handedness, hasCues)
    private val gate = PlacementGate(holdMs)
    private var lastFrameMs = 0L

    var status: ViewStatus = ViewStatus.UNKNOWN
        private set

    val view: CameraView? get() = viewMonitor.view

    val isStarted: Boolean get() = gate.state == GateState.STARTED

    val allowsFeedback: Boolean get() = view?.let(hasCues) ?: true

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): ViewStatus {
        lastFrameMs = timestampMs
        viewMonitor.onFrame(keypoints, timestampMs)
        refreshStatus()
        gate.update(view?.let(hasCues) == true, timestampMs)
        return status
    }

    /**
     * To be called once per settled stroke with the stroke's own angle
     * ([com.ttcoachai.shared.analysis.CameraViewEstimator.estimateForStroke]); returns [view].
     */
    fun onStroke(strokeAngleDeg: Float?): CameraView? {
        viewMonitor.onStroke(strokeAngleDeg)
        refreshStatus()
        return view
    }

    /** "Start anyway". */
    fun bypass() {
        gate.bypass()
    }

    private fun refreshStatus() {
        val next = when (view) {
            null -> ViewStatus.UNKNOWN
            CameraView.SIDE -> ViewStatus.SIDE
            CameraView.FRONT_45 -> ViewStatus.FRONT_45
            CameraView.FRONT -> ViewStatus.FRONT
            CameraView.BEHIND -> ViewStatus.BEHIND
        }
        // A new status restarts the hold clock.
        if (next != status) gate.update(false, lastFrameMs)
        status = next
    }
}
