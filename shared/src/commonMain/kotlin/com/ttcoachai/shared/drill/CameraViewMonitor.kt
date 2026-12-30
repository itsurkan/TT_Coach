package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.models.Keypoint2D

/**
 * Rolling camera-side verdict over the head samples of the last [WINDOW_MS]
 * (see [CameraViewEstimator]). Ready at >= [MIN_SAMPLES] samples spanning >= [MIN_SPAN_MS].
 *
 * The first ready verdict is taken at once. Another view becomes a candidate only when the angle
 * leaves the current view's bounds by more than [LEAVE_SLACK_DEG]. With [sticky] off the candidate
 * is taken at once; with [sticky] on (mid-session) only after the same candidate held for
 * [STICKY_HOLD_MS] without a break. While the window is not ready (player left the frame) [view]
 * keeps its last value and the candidate clock resets. Not thread-safe: call from one thread.
 */
class CameraViewMonitor(private val aspectRatio: Float) {

    private val timestamps = ArrayDeque<Long>()
    private val samples = ArrayDeque<CameraViewEstimator.HeadSample>()

    var view: CameraView? = null
        private set

    /** Angle of the current window; null while the window is not ready. */
    var angleDeg: Float? = null
        private set

    var sticky: Boolean = false

    private var candidate: CameraView? = null
    private var candidateSinceMs = 0L

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): CameraView? {
        CameraViewEstimator.headSample(keypoints, aspectRatio)?.let {
            timestamps.addLast(timestampMs)
            samples.addLast(it)
        }
        while (timestamps.isNotEmpty() && timestamps.first() < timestampMs - WINDOW_MS) {
            timestamps.removeFirst()
            samples.removeFirst()
        }
        val ready = samples.size >= MIN_SAMPLES && timestamps.last() - timestamps.first() >= MIN_SPAN_MS
        angleDeg = if (ready) CameraViewEstimator.angleDeg(samples) else null
        val angle = angleDeg
        val current = view
        when {
            angle == null -> candidate = null
            current == null -> view = CameraViewEstimator.classify(angle)
            CameraViewEstimator.isConsistent(angle, current, LEAVE_SLACK_DEG) -> candidate = null
            else -> offerCandidate(CameraViewEstimator.classify(angle), timestampMs)
        }
        return view
    }

    fun reset() {
        timestamps.clear()
        samples.clear()
        view = null
        angleDeg = null
        sticky = false
        candidate = null
    }

    private fun offerCandidate(next: CameraView, nowMs: Long) {
        if (next != candidate) {
            candidate = next
            candidateSinceMs = nowMs
        }
        if (!sticky || nowMs - candidateSinceMs >= STICKY_HOLD_MS) {
            view = next
            candidate = null
        }
    }

    private companion object {
        const val WINDOW_MS = 3000L
        const val MIN_SAMPLES = 8
        const val MIN_SPAN_MS = 1500L
        const val LEAVE_SLACK_DEG = 4f
        const val STICKY_HOLD_MS = 4000L
    }
}
