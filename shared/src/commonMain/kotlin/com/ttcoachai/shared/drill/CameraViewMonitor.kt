package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D

/**
 * Rolling camera-side verdict over the shoulder and head samples of the last [WINDOW_MS]
 * (see [CameraViewEstimator]). Ready at >= [MIN_SAMPLES] samples spanning >= [MIN_SPAN_MS].
 * An angle "fits" a view when it is consistent with it with a slack of [LEAVE_SLACK_DEG].
 *
 * Provisional (at first): [view] follows the window at once, as soon as the angle no longer fits.
 * The first seconds are often wrong because the player is still walking into position.
 *
 * Confirmed (from two strokes in a row that fit [view], see [onStroke]): a view without cues
 * ([hasCues]) has nothing to protect, so once the angle no longer fits it, [view] follows the window
 * at once and is provisional again. For a view with cues, time alone never changes
 * the view, so turning to the phone or picking up balls changes nothing. It changes only on a
 * stroke, when the window has pointed at the same other view for [CANDIDATE_HOLD_MS] without a
 * break and this stroke and the previous one both fit it. While the window is not ready (player
 * left the frame) [view] keeps its last value and the candidate clock resets.
 * Not thread-safe: call from one thread.
 */
class CameraViewMonitor(
    private val aspectRatio: Float,
    private val handedness: Handedness,
    /** Whether the drill can cue anything from that view; read on every call. */
    private val hasCues: (CameraView) -> Boolean = { view -> ViewCuePolicy.hasCues(view) { true } }
) {

    private val timestamps = ArrayDeque<Long>()
    private val samples = ArrayDeque<CameraViewEstimator.ViewSample>()

    var view: CameraView? = null
        private set

    /** Angle of the current window; null while the window is not ready. */
    var angleDeg: Float? = null
        private set

    var isConfirmed: Boolean = false
        private set

    private var candidate: CameraView? = null
    private var candidateSinceMs = 0L
    private var lastFrameMs = 0L
    private var previousStrokeDeg: Float? = null

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): CameraView? {
        lastFrameMs = timestampMs
        CameraViewEstimator.viewSample(keypoints, aspectRatio)?.let {
            timestamps.addLast(timestampMs)
            samples.addLast(it)
        }
        while (timestamps.isNotEmpty() && timestamps.first() < timestampMs - WINDOW_MS) {
            timestamps.removeFirst()
            samples.removeFirst()
        }
        val ready = samples.size >= MIN_SAMPLES && timestamps.last() - timestamps.first() >= MIN_SPAN_MS
        angleDeg = if (ready) CameraViewEstimator.angleDeg(samples, handedness) else null
        val angle = angleDeg
        val current = view
        when {
            angle == null -> candidate = null
            current == null -> view = CameraViewEstimator.classify(angle)
            fits(angle, current) -> candidate = null
            !isConfirmed || !hasCues(current) -> {
                view = CameraViewEstimator.classify(angle)
                isConfirmed = false
                candidate = null
            }
            else -> offerCandidate(CameraViewEstimator.classify(angle), timestampMs)
        }
        return view
    }

    /** To be called once per stroke with the stroke's own angle; null changes nothing. */
    fun onStroke(strokeAngleDeg: Float?): CameraView? {
        if (strokeAngleDeg == null) return view
        val previous = previousStrokeDeg
        previousStrokeDeg = strokeAngleDeg
        if (previous == null) return view
        fun bothFit(v: CameraView) = fits(previous, v) && fits(strokeAngleDeg, v)
        val next = candidate
        if (!isConfirmed) {
            val current = view
            if (current != null && bothFit(current)) isConfirmed = true
        } else if (next != null && lastFrameMs - candidateSinceMs >= CANDIDATE_HOLD_MS && bothFit(next)) {
            view = next
            candidate = null
        }
        return view
    }

    fun reset() {
        timestamps.clear()
        samples.clear()
        view = null
        angleDeg = null
        isConfirmed = false
        candidate = null
        previousStrokeDeg = null
    }

    private fun offerCandidate(next: CameraView, nowMs: Long) {
        if (next != candidate) {
            candidate = next
            candidateSinceMs = nowMs
        }
    }

    private fun fits(angleDeg: Float, view: CameraView) =
        CameraViewEstimator.isConsistent(angleDeg, view, LEAVE_SLACK_DEG)

    private companion object {
        const val WINDOW_MS = 3000L
        const val MIN_SAMPLES = 8
        const val MIN_SPAN_MS = 1500L
        const val LEAVE_SLACK_DEG = 4f
        const val CANDIDATE_HOLD_MS = 4000L
    }
}
