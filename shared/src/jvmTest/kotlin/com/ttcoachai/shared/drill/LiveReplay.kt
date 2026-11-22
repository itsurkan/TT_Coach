package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseSequence2D

/** Frame-by-frame replay of a recorded stream through [LiveDrillSession] (standard/Andrii mode). */
internal fun replayLive(seq: PoseSequence2D, cameraYawDeg: Float?, useDefaultYaw: Boolean = false): List<RepEvent> {
    val aspect = seq.videoWidth.toFloat() / seq.videoHeight
    val session = if (useDefaultYaw) {
        LiveDrillSession(
            baseline = ShippedBaselines.FOREHAND_ANDRII,
            aspectRatio = aspect,
            rules = emptyList(),
            metricBands = ShippedBaselines.defaultBands()
        )
    } else {
        LiveDrillSession(
            baseline = ShippedBaselines.FOREHAND_ANDRII,
            aspectRatio = aspect,
            rules = emptyList(),
            cameraYawDeg = cameraYawDeg,
            metricBands = ShippedBaselines.defaultBands()
        )
    }
    val reps = mutableListOf<RepEvent>()
    session.onRep = { reps += it }
    for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
    return reps
}

/** Left-handed mirror of a recording: flips x and swaps every COCO-17 left/right pair (odd<->even index; nose fixed). */
internal fun mirrorPose(seq: PoseSequence2D): PoseSequence2D {
    fun swap(i: Int) = if (i == 0) 0 else if (i % 2 == 1) i + 1 else i - 1
    return seq.copy(frames = seq.frames.map { f ->
        if (f.keypoints.isEmpty()) f else f.copy(keypoints = List(f.keypoints.size) { i ->
            val k = f.keypoints[swap(i)]
            Keypoint2D(1f - k.x, k.y, k.score)
        })
    })
}
