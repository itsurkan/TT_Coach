package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.models.Keypoint2D

/** What the app knows about the camera position. UNCLEAR: head and shoulders disagree. */
enum class ViewStatus { UNKNOWN, SIDE, FRONT_45, FRONT, BEHIND, UNCLEAR }

/**
 * Camera side ([CameraViewMonitor]), the shoulder check ([CameraPlacementMonitor]) and the start
 * gate in one place. The session starts once the same status out of SIDE / FRONT_45 / FRONT held
 * for `holdMs`, or on [bypass]. The camera side stays provisional after that until strokes confirm
 * it (see [CameraViewMonitor]). Not thread-safe: call from one thread.
 */
class ViewPlacementTracker(aspectRatio: Float, holdMs: Long = 1500L) {
    private val viewMonitor = CameraViewMonitor(aspectRatio)
    private val shoulderMonitor = CameraPlacementMonitor(aspectRatio)
    private val gate = PlacementGate(holdMs)
    private var shoulders = PlacementState.UNKNOWN
    private var lastFrameMs = 0L

    var status: ViewStatus = ViewStatus.UNKNOWN
        private set

    val view: CameraView? get() = viewMonitor.view

    val isStarted: Boolean get() = gate.state == GateState.STARTED

    val allowsFeedback: Boolean get() = status != ViewStatus.BEHIND && status != ViewStatus.UNCLEAR

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): ViewStatus {
        lastFrameMs = timestampMs
        viewMonitor.onFrame(keypoints, timestampMs)
        shoulders = shoulderMonitor.onFrame(keypoints, timestampMs)
        refreshStatus()
        gate.update(
            status == ViewStatus.SIDE || status == ViewStatus.FRONT_45 || status == ViewStatus.FRONT,
            timestampMs
        )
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
            CameraView.SIDE ->
                if (shoulders == PlacementState.NOT_SIDE_ON) ViewStatus.UNCLEAR else ViewStatus.SIDE
            CameraView.FRONT_45 -> ViewStatus.FRONT_45
            CameraView.FRONT -> ViewStatus.FRONT
            CameraView.BEHIND -> ViewStatus.BEHIND
        }
        // A new status restarts the hold clock.
        if (next != status) gate.update(false, lastFrameMs)
        status = next
    }
}
