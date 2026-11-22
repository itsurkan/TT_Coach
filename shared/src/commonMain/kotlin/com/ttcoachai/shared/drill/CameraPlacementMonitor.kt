package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.CameraAngleEstimator
import com.ttcoachai.shared.models.Keypoint2D

enum class PlacementState { UNKNOWN, SIDE_ON, NOT_SIDE_ON }

/**
 * Rolling camera-placement verdict: p20 of per-frame yaw over the last [windowMs]
 * (same estimator as [CameraAngleEstimator]), with hysteresis so borderline
 * placements do not flicker. Readiness: at least [minFrames] valid (non-null yaw) frames
 * whose timestamps span at least [minSpanMs] within the window (works on slow, ~4 fps backends).
 */
class CameraPlacementMonitor(
    private val aspectRatio: Float,
    private val windowMs: Long = 2500,
    private val minFrames: Int = 8,
    private val minSpanMs: Long = 1500,
    private val enterNotSideOnDeg: Float = 20f,
    private val returnSideOnDeg: Float = 15f
) {
    private val tsRing = ArrayDeque<Long>()
    private val yawRing = ArrayDeque<Float>()

    var state: PlacementState = PlacementState.UNKNOWN
        private set
    var lastP20Deg: Float? = null
        private set

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): PlacementState {
        val yaw = if (keypoints.isEmpty()) null else
            CameraAngleEstimator.frameYawDeg(keypoints, aspectRatio, AngleCalculations2D.DEFAULT_MIN_SCORE)
        if (yaw != null) {
            tsRing.addLast(timestampMs)
            yawRing.addLast(yaw)
        }
        while (tsRing.isNotEmpty() && tsRing.first() < timestampMs - windowMs) {
            tsRing.removeFirst()
            yawRing.removeFirst()
        }
        if (yawRing.size < minFrames || tsRing.last() - tsRing.first() < minSpanMs) {
            lastP20Deg = null
            state = PlacementState.UNKNOWN
            return state
        }
        val p20 = CameraAngleEstimator.percentile(yawRing.toList(), CameraAngleEstimator.YAW_PERCENTILE)
        lastP20Deg = p20
        state = when (state) {
            PlacementState.NOT_SIDE_ON ->
                if (p20 < returnSideOnDeg) PlacementState.SIDE_ON else PlacementState.NOT_SIDE_ON
            PlacementState.UNKNOWN, PlacementState.SIDE_ON ->
                if (p20 > enterNotSideOnDeg) PlacementState.NOT_SIDE_ON else PlacementState.SIDE_ON
        }
        return state
    }

    fun reset() {
        tsRing.clear()
        yawRing.clear()
        state = PlacementState.UNKNOWN
        lastP20Deg = null
    }
}
