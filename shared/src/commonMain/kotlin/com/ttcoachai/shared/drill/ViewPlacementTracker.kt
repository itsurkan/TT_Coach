package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.models.Keypoint2D

/** What the app knows about the camera position. UNCLEAR: head and shoulders disagree. */
enum class ViewStatus { UNKNOWN, SIDE, FRONT_45, FRONT, BEHIND, UNCLEAR }

/**
 * Camera side ([CameraViewMonitor]), the shoulder check ([CameraPlacementMonitor]) and the start
 * gate in one place. The session starts once the same status out of SIDE / FRONT_45 / FRONT held
 * for `holdMs`, or on [bypass]; from then on a view change needs to hold longer.
 * Not thread-safe: call from one thread.
 */
class ViewPlacementTracker(aspectRatio: Float, holdMs: Long = 1500L) {
    private val viewMonitor = CameraViewMonitor(aspectRatio)
    private val shoulderMonitor = CameraPlacementMonitor(aspectRatio)
    private val gate = PlacementGate(holdMs)

    var status: ViewStatus = ViewStatus.UNKNOWN
        private set

    val view: CameraView? get() = viewMonitor.view

    val isStarted: Boolean get() = gate.state == GateState.STARTED

    val allowsFeedback: Boolean get() = status != ViewStatus.BEHIND && status != ViewStatus.UNCLEAR

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): ViewStatus {
        val view = viewMonitor.onFrame(keypoints, timestampMs)
        val shoulders = shoulderMonitor.onFrame(keypoints, timestampMs)
        val next = when (view) {
            null -> ViewStatus.UNKNOWN
            CameraView.SIDE ->
                if (shoulders == PlacementState.NOT_SIDE_ON) ViewStatus.UNCLEAR else ViewStatus.SIDE
            CameraView.FRONT_45 -> ViewStatus.FRONT_45
            CameraView.FRONT -> ViewStatus.FRONT
            CameraView.BEHIND -> ViewStatus.BEHIND
        }
        // A new status restarts the hold clock.
        if (next != status) gate.update(false, timestampMs)
        status = next
        gate.update(next == ViewStatus.SIDE || next == ViewStatus.FRONT_45 || next == ViewStatus.FRONT, timestampMs)
        if (isStarted) viewMonitor.sticky = true
        return status
    }

    /** "Start anyway". */
    fun bypass() {
        gate.bypass()
        viewMonitor.sticky = true
    }
}
