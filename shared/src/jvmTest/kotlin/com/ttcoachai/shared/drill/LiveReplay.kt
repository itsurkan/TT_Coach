package com.ttcoachai.shared.drill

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
