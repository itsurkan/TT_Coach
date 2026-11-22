package com.ttcoachai.pose

// PoseBackendFactory.kt
//
// Single resolution point from the persisted PoseBackendVariant (Settings) to a live PoseBackend.
// Calibration and live training both go through THIS factory so baseline keypoint characteristics
// always match the backend that actually produced them at feedback time — never construct
// MediaPipePoseLandmarkerBackend directly from a live drill/calibration site.

import android.content.Context
import com.google.mediapipe.tasks.core.Delegate
import com.ttcoachai.managers.SettingsManager

/**
 * MediaPipe PoseLandmarker model + delegate combination selectable from Settings. Persisted via
 * [SettingsManager.getPoseBackendVariant]/[SettingsManager.setPoseBackendVariant] (stored as the
 * enum name; unknown/missing stored value falls back to [MEDIAPIPE_LITE_GPU]).
 */
enum class PoseBackendVariant(val modelAssetName: String, val delegate: Delegate) {
    MEDIAPIPE_LITE_GPU("pose_landmarker_lite.task", Delegate.GPU),
    MEDIAPIPE_LITE_CPU("pose_landmarker_lite.task", Delegate.CPU),
    MEDIAPIPE_FULL_GPU("pose_landmarker_full.task", Delegate.GPU),
    MEDIAPIPE_FULL_CPU("pose_landmarker_full.task", Delegate.CPU);

    /** Stable lower-case label stamped into uploaded session JSON, e.g. "mediapipe-pose-lite-gpu". */
    fun modelLabel(): String = "mediapipe-pose-" + name.removePrefix("MEDIAPIPE_").lowercase().replace('_', '-')
}

/** Resolves the live [PoseBackend] from the persisted [PoseBackendVariant]. */
object PoseBackendFactory {
    /**
     * Reads the persisted variant from [SettingsManager] and constructs the matching
     * [MediaPipePoseLandmarkerBackend]. Throws on failure (bad model asset, unsupported GPU
     * delegate, etc.) — same contract as that backend's constructor. Callers should wrap this
     * call in try/catch.
     */
    fun create(context: Context): PoseBackend = create(context, SettingsManager(context).getPoseBackendVariant())

    /** Builds the backend for an already-resolved [variant] (callers that also stamp the variant elsewhere). */
    fun create(context: Context, variant: PoseBackendVariant): PoseBackend =
        MediaPipePoseLandmarkerBackend(context, variant.modelAssetName, variant.delegate)
}
